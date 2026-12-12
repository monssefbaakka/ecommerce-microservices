package com.monssef.hrsyncservice.export;

import com.monssef.hrsyncservice.hr.SyncOutcome;
import com.monssef.hrsyncservice.sap.SapClient;
import com.monssef.hrsyncservice.sap.SapRejectedException;
import com.monssef.hrsyncservice.sap.SapUnavailableException;
import com.monssef.hrsyncservice.synclog.SyncDirection;
import com.monssef.hrsyncservice.synclog.SyncLogService;
import com.monssef.hrsyncservice.synclog.SyncReport;
import com.monssef.hrsyncservice.synclog.SyncTrigger;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Writes a new employee of hr-service into SAP SuccessFactors, unless SAP already has them. SAP is the reference: an
 * employee created in hr-service by the import came from SAP, and its employee.created must not write them back.
 * Only someone hired in hr-service first is missing in SAP, and only them are written. No loop either way: the import
 * finds them in SAP the next night, the same as in hr-service, UNCHANGED.
 * Each attempt is a line of the sync log (HR_TO_SAP): created, skipped because already in SAP, or failed.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NewHireExport {

    private final SapClient sap;
    private final NewHireMapper mapper;
    private final SyncLogService logs;

    /**
     * @throws SapUnavailableException SAP down: the event is tried again, then goes to the dead letter queue
     * @throws SapRejectedException    SAP refused the employee: the same answer every time, logged and passed on
     */
    public void send(EmployeeCreated employee) {
        check(employee);
        String number = employee.employeeNumber();
        Long logId = logs.start(SyncDirection.HR_TO_SAP, SyncTrigger.EVENT, number);
        SyncReport report = new SyncReport();
        report.read(1);
        try {
            if (sap.userExists(number)) {
                report.count(SyncOutcome.SKIPPED);
                logs.finish(logId, report);
                log.debug("Employee {} already in SAP: not written", number);
                return;
            }
            sap.upsert(mapper.entities(employee));
            report.count(SyncOutcome.CREATED);
            logs.finish(logId, report);
            log.info("Employee {} written to SAP", number);
        } catch (SapUnavailableException e) {
            logs.fail(logId, report, e.getReason() + " (the event is tried again)");
            throw e;
        } catch (SapRejectedException e) {
            report.fail(number, e.getMessage());
            logs.fail(logId, report, "Refused by SAP");
            throw e;
        }
    }

    // A version this service does not read, or an event without what SAP needs: refused before calling SAP
    private static void check(EmployeeCreated employee) {
        if (employee.eventVersion() != EmployeeCreated.VERSION) {
            throw new IllegalArgumentException("Unsupported version %d of employee.created".formatted(employee.eventVersion()));
        }
        if (employee.employeeNumber() == null || employee.employeeEmail() == null || employee.employeeFirstName() == null
                || employee.employeeLastName() == null || employee.hireDate() == null
                || employee.departmentCode() == null || employee.positionTitle() == null) {
            throw new IllegalArgumentException("employee.created of %s misses a field SAP needs"
                    .formatted(employee.employeeNumber()));
        }
    }
}
