package com.monssef.hrsyncservice.sync;

import com.monssef.hrsyncservice.client.ServiceUnavailableException;
import com.monssef.hrsyncservice.hr.EmployeeSyncRequest;
import com.monssef.hrsyncservice.hr.EmployeeSyncResult;
import com.monssef.hrsyncservice.hr.HrClient;
import com.monssef.hrsyncservice.hr.SyncOutcome;
import com.monssef.hrsyncservice.sap.SapClient;
import com.monssef.hrsyncservice.sap.SapEmployee;
import com.monssef.hrsyncservice.sap.SapRejectedException;
import com.monssef.hrsyncservice.sap.SapUnavailableException;
import com.monssef.hrsyncservice.sync.EmployeeMapper.MappedEmployee;
import com.monssef.hrsyncservice.synclog.SyncDirection;
import com.monssef.hrsyncservice.synclog.SyncLogService;
import com.monssef.hrsyncservice.synclog.SyncReport;
import com.monssef.hrsyncservice.synclog.SyncTrigger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.task.SyncTaskExecutor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EmployeeImportTest {

    private static final Long LOG_ID = 7L;

    @Mock
    private SapClient sap;
    @Mock
    private EmployeeMapper mapper;
    @Mock
    private HrClient hr;
    @Mock
    private SyncLogService logs;

    private EmployeeImport employeeImport;

    @BeforeEach
    void setUp() {
        // The background thread replaced by the calling one: the test sees the end of the import
        employeeImport = new EmployeeImport(sap, mapper, hr, logs, new SyncTaskExecutor());
    }

    @Test
    void start_shouldSendEveryEmployee_managersFirst_andCountWhatHrServiceDid() {
        startsAs(SyncTrigger.MANUAL, "admin@example.com");
        SapEmployee report = sap("E002", "E001");
        SapEmployee manager = sap("E001", null);
        when(sap.employees()).thenReturn(List.of(report, manager));
        mapsAsIs(report, manager);
        when(hr.upsert(eq("E001"), any())).thenReturn(result("E001", SyncOutcome.UNCHANGED));
        when(hr.upsert(eq("E002"), any())).thenReturn(result("E002", SyncOutcome.CREATED));

        assertThat(employeeImport.start(SyncTrigger.MANUAL, "admin@example.com")).isEqualTo(LOG_ID);

        InOrder order = inOrder(hr);
        order.verify(hr).upsert(eq("E001"), any());
        order.verify(hr).upsert(eq("E002"), any());
        SyncReport finished = finishedReport();
        assertThat(finished.read()).isEqualTo(2);
        assertThat(finished.created()).isEqualTo(1);
        assertThat(finished.unchanged()).isEqualTo(1);
        assertThat(finished.failed()).isZero();
    }

    @Test
    void start_shouldLogAnEmployeeSapGaveIncomplete_andGoOn() {
        startsAs(SyncTrigger.MANUAL, "admin@example.com");
        SapEmployee incomplete = sap("E003", null);
        SapEmployee fine = sap("E001", null);
        when(sap.employees()).thenReturn(List.of(incomplete, fine));
        when(mapper.map(incomplete)).thenThrow(new InvalidEmployeeException("Employee E003 has no email (User.email) in SAP"));
        when(mapper.map(fine)).thenReturn(mapped(fine));
        when(hr.upsert(eq("E001"), any())).thenReturn(result("E001", SyncOutcome.UPDATED));

        employeeImport.start(SyncTrigger.MANUAL, "admin@example.com");

        verify(hr, never()).upsert(eq("E003"), any());
        SyncReport finished = finishedReport();
        assertThat(finished.updated()).isEqualTo(1);
        assertThat(finished.errors()).containsExactly(
                new SyncReport.Error("E003", "Employee E003 has no email (User.email) in SAP"));
    }

    @Test
    void start_shouldLogAnEmployeeHrServiceRefused_withItsReason_andGoOn() {
        startsAs(SyncTrigger.MANUAL, "admin@example.com");
        SapEmployee refused = sap("E001", null);
        SapEmployee next = sap("E002", null);
        when(sap.employees()).thenReturn(List.of(refused, next));
        mapsAsIs(refused, next);
        when(hr.upsert(eq("E001"), any()))
                .thenThrow(new ResponseStatusException(HttpStatus.CONFLICT, "Email already used: e001@example.com"));
        when(hr.upsert(eq("E002"), any())).thenReturn(result("E002", SyncOutcome.TERMINATED));

        employeeImport.start(SyncTrigger.MANUAL, "admin@example.com");

        SyncReport finished = finishedReport();
        assertThat(finished.terminated()).isEqualTo(1);
        assertThat(finished.errors()).containsExactly(new SyncReport.Error("E001", "Email already used: e001@example.com"));
    }

    @Test
    void start_shouldStopAtOnce_whenHrServiceIsDown_keepingWhatWasDone() {
        startsAs(SyncTrigger.MANUAL, "admin@example.com");
        SapEmployee first = sap("E001", null);
        SapEmployee second = sap("E002", null);
        SapEmployee third = sap("E003", null);
        when(sap.employees()).thenReturn(List.of(first, second, third));
        mapsAsIs(first, second, third);
        when(hr.upsert(eq("E001"), any())).thenReturn(result("E001", SyncOutcome.CREATED));
        when(hr.upsert(eq("E002"), any())).thenThrow(new ServiceUnavailableException("HR service"));

        employeeImport.start(SyncTrigger.MANUAL, "admin@example.com");

        verify(hr, never()).upsert(eq("E003"), any());
        ArgumentCaptor<SyncReport> report = ArgumentCaptor.forClass(SyncReport.class);
        verify(logs).fail(eq(LOG_ID), report.capture(), eq("HR service unavailable"));
        assertThat(report.getValue().created()).isEqualTo(1);
        verify(logs, never()).finish(any(), any());
    }

    @Test
    void start_shouldFail_whenSapIsUnavailable_withoutCallingHrService() {
        startsAs(SyncTrigger.MANUAL, "admin@example.com");
        when(sap.employees()).thenThrow(new SapUnavailableException("GET EmpEmployment did not answer"));

        employeeImport.start(SyncTrigger.MANUAL, "admin@example.com");

        verify(logs).fail(eq(LOG_ID), any(), eq("SAP SuccessFactors unavailable: GET EmpEmployment did not answer"));
        verifyNoInteractions(hr);
    }

    @Test
    void start_shouldFail_whenSapRejectsTheQuery() {
        startsAs(SyncTrigger.MANUAL, "admin@example.com");
        when(sap.employees()).thenThrow(new SapRejectedException("GET EmpEmployment refused by SAP (400): bad"));

        employeeImport.start(SyncTrigger.MANUAL, "admin@example.com");

        verify(logs).fail(eq(LOG_ID), any(), eq("GET EmpEmployment refused by SAP (400): bad"));
    }

    @Test
    void start_shouldFail_onAnUnexpectedError_ratherThanStayRunning() {
        startsAs(SyncTrigger.MANUAL, "admin@example.com");
        when(sap.employees()).thenThrow(new IllegalArgumentException("Not an OData date: 2024-03-01"));

        employeeImport.start(SyncTrigger.MANUAL, "admin@example.com");

        verify(logs).fail(eq(LOG_ID), any(), eq("Unexpected error: Not an OData date: 2024-03-01"));
    }

    @Test
    void start_shouldGive409_whileAnotherImportIsRunning() {
        when(logs.start(SyncDirection.SAP_TO_HR, SyncTrigger.MANUAL, "admin@example.com"))
                .thenThrow(new DataIntegrityViolationException("sync_log_one_running_import"));

        assertThatThrownBy(() -> employeeImport.start(SyncTrigger.MANUAL, "admin@example.com"))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("An import is already running")
                .extracting(e -> ((ResponseStatusException) e).getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        verifyNoInteractions(sap);
    }

    @Test
    void runNow_shouldImportOnTheCallingThread() {
        startsAs(SyncTrigger.SCHEDULED, null);
        when(sap.employees()).thenReturn(List.of());

        assertThat(employeeImport.runNow(SyncTrigger.SCHEDULED, null)).isEqualTo(LOG_ID);

        verify(logs, times(1)).finish(eq(LOG_ID), any());
    }

    private void startsAs(SyncTrigger trigger, String by) {
        when(logs.start(SyncDirection.SAP_TO_HR, trigger, by)).thenReturn(LOG_ID);
    }

    private void mapsAsIs(SapEmployee... employees) {
        for (SapEmployee employee : employees) {
            when(mapper.map(employee)).thenReturn(mapped(employee));
        }
    }

    private SyncReport finishedReport() {
        ArgumentCaptor<SyncReport> report = ArgumentCaptor.forClass(SyncReport.class);
        verify(logs).finish(eq(LOG_ID), report.capture());
        verify(logs, never()).fail(any(), any(), anyString());
        return report.getValue();
    }

    private static SapEmployee sap(String userId, String managerId) {
        return new SapEmployee(userId, "First", "Last", userId.toLowerCase() + "@example.com", LocalDate.of(2024, 1, 1),
                null, "FIN", "ACC", managerId);
    }

    private static MappedEmployee mapped(SapEmployee employee) {
        return new MappedEmployee(employee.userId(), new EmployeeSyncRequest(employee.firstName(), employee.lastName(),
                employee.email(), employee.startDate(), "FIN", "Finance", "Comptable", employee.managerId(), null));
    }

    private static EmployeeSyncResult result(String number, SyncOutcome outcome) {
        return new EmployeeSyncResult(1L, number, outcome);
    }
}
