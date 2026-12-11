package com.monssef.hrsyncservice.sync;

import com.monssef.hrsyncservice.client.ServiceUnavailableException;
import com.monssef.hrsyncservice.hr.HrClient;
import com.monssef.hrsyncservice.sap.SapClient;
import com.monssef.hrsyncservice.sap.SapEmployee;
import com.monssef.hrsyncservice.sap.SapRejectedException;
import com.monssef.hrsyncservice.sap.SapUnavailableException;
import com.monssef.hrsyncservice.sync.EmployeeMapper.MappedEmployee;
import com.monssef.hrsyncservice.synclog.SyncDirection;
import com.monssef.hrsyncservice.synclog.SyncLogService;
import com.monssef.hrsyncservice.synclog.SyncReport;
import com.monssef.hrsyncservice.synclog.SyncTrigger;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;

/**
 * Imports the employees of SAP SuccessFactors into hr-service: reads every employment, maps each one, sends them
 * managers first, each by its number (PUT, idempotent: an employee unchanged in SAP stays UNCHANGED). SAP is the
 * reference for who works in the company; what SAP does not give (phone, dependents, contracts) stays in hr-service.
 * <p>
 * An employee that fails (missing field in SAP, refused by hr-service) is written to the log and the import goes on.
 * SAP or hr-service unavailable stops it, FAILED, with what was done until then: the next import does the rest.
 */
@Slf4j
@Service
public class EmployeeImport {

    private final SapClient sap;
    private final EmployeeMapper mapper;
    private final HrClient hr;
    private final SyncLogService logs;
    private final TaskExecutor executor;

    public EmployeeImport(SapClient sap, EmployeeMapper mapper, HrClient hr, SyncLogService logs,
                          @Qualifier("applicationTaskExecutor") TaskExecutor executor) {
        this.sap = sap;
        this.mapper = mapper;
        this.hr = hr;
        this.logs = logs;
        this.executor = executor;
    }

    /**
     * Starts an import in the background and returns the id of its log line at once: an import of hundreds of
     * employees outlasts an HTTP request. 409 while another import is running.
     */
    public Long start(SyncTrigger trigger, String triggeredBy) {
        Long id = begin(trigger, triggeredBy);
        executor.execute(() -> run(id));
        return id;
    }

    // The same on the calling thread: the nightly job, whose thread has nothing else to do
    public Long runNow(SyncTrigger trigger, String triggeredBy) {
        Long id = begin(trigger, triggeredBy);
        run(id);
        return id;
    }

    private Long begin(SyncTrigger trigger, String triggeredBy) {
        try {
            return logs.start(SyncDirection.SAP_TO_HR, trigger, triggeredBy);
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An import is already running");
        }
    }

    private void run(Long id) {
        SyncReport report = new SyncReport();
        log.info("Import {} started", id);
        try {
            List<SapEmployee> employees = sap.employees();
            report.read(employees.size());
            for (MappedEmployee employee : ManagersFirst.order(map(employees, report))) {
                send(employee, report);
            }
            logs.finish(id, report);
            log.info("Import {} finished: {} read, {} created, {} updated, {} terminated, {} failed", id, report.read(),
                    report.created(), report.updated(), report.terminated(), report.failed());
        } catch (SapUnavailableException | ServiceUnavailableException e) {
            log.warn("Import {} stopped: {}", id, e.getReason());
            logs.fail(id, report, e.getReason());
        } catch (SapRejectedException e) {
            log.warn("Import {} stopped: {}", id, e.getMessage());
            logs.fail(id, report, e.getMessage());
        } catch (RuntimeException e) {
            log.error("Import {} stopped by an unexpected error", id, e);
            logs.fail(id, report, "Unexpected error: " + e.getMessage());
        }
    }

    private List<MappedEmployee> map(List<SapEmployee> employees, SyncReport report) {
        List<MappedEmployee> mapped = new ArrayList<>(employees.size());
        for (SapEmployee employee : employees) {
            try {
                mapped.add(mapper.map(employee));
            } catch (InvalidEmployeeException e) {
                report.fail(employee.userId(), e.getMessage());
            }
        }
        return mapped;
    }

    private void send(MappedEmployee employee, SyncReport report) {
        try {
            report.count(hr.upsert(employee.employeeNumber(), employee.request()).outcome());
        } catch (ServiceUnavailableException e) {
            throw e; // hr-service down: the next employees would fail the same way
        } catch (ResponseStatusException e) {
            // 400 / 404 / 409: refused, with the reason of hr-service (a manager not known yet, an email already used)
            report.fail(employee.employeeNumber(), e.getReason());
        }
    }
}
