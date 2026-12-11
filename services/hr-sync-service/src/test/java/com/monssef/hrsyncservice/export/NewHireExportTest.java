package com.monssef.hrsyncservice.export;

import com.monssef.hrsyncservice.sap.SapClient;
import com.monssef.hrsyncservice.sap.SapRejectedException;
import com.monssef.hrsyncservice.sap.SapUnavailableException;
import com.monssef.hrsyncservice.synclog.SyncDirection;
import com.monssef.hrsyncservice.synclog.SyncLogService;
import com.monssef.hrsyncservice.synclog.SyncReport;
import com.monssef.hrsyncservice.synclog.SyncTrigger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NewHireExportTest {

    private static final EmployeeCreated SALMA = new EmployeeCreated(1, "E002", "salma.idrissi@example.com", "Salma",
            "Idrissi", LocalDate.of(2024, 3, 1), "Comptable", "FIN", "E001");
    private static final List<Map<String, Object>> ENTITIES = List.of(Map.of("userId", "E002"));

    @Mock
    private SapClient sap;
    @Mock
    private NewHireMapper mapper;
    @Mock
    private SyncLogService logs;

    @InjectMocks
    private NewHireExport export;

    @Test
    void send_shouldWriteAnEmployeeSapDoesNotHave() {
        when(logs.start(SyncDirection.HR_TO_SAP, SyncTrigger.EVENT, "E002")).thenReturn(3L);
        when(sap.userExists("E002")).thenReturn(false);
        when(mapper.entities(SALMA)).thenReturn(ENTITIES);

        export.send(SALMA);

        verify(sap).upsert(ENTITIES);
        SyncReport report = finished(3L);
        assertThat(report.read()).isEqualTo(1);
        assertThat(report.created()).isEqualTo(1);
    }

    @Test
    void send_shouldNotWriteAnEmployeeSapAlreadyHas_noLoopWithTheImport() {
        when(logs.start(SyncDirection.HR_TO_SAP, SyncTrigger.EVENT, "E002")).thenReturn(3L);
        when(sap.userExists("E002")).thenReturn(true);

        export.send(SALMA);

        verify(sap, never()).upsert(anyList());
        assertThat(finished(3L).skipped()).isEqualTo(1);
    }

    @Test
    void send_shouldLogAndPassOn_whenSapIsUnavailable_forTheEventToBeTriedAgain() {
        when(logs.start(SyncDirection.HR_TO_SAP, SyncTrigger.EVENT, "E002")).thenReturn(3L);
        SapUnavailableException down = new SapUnavailableException("GET User did not answer");
        when(sap.userExists("E002")).thenThrow(down);

        assertThatThrownBy(() -> export.send(SALMA)).isSameAs(down);

        verify(logs).fail(eq(3L), any(),
                eq("SAP SuccessFactors unavailable: GET User did not answer (the event is tried again)"));
    }

    @Test
    void send_shouldLogWhySapRefusedTheEmployee_andPassItOn() {
        when(logs.start(SyncDirection.HR_TO_SAP, SyncTrigger.EVENT, "E002")).thenReturn(3L);
        when(sap.userExists("E002")).thenReturn(false);
        when(mapper.entities(SALMA)).thenReturn(ENTITIES);
        SapRejectedException refused = new SapRejectedException("Upsert refused by SAP: EmpJob: Invalid department FIN");
        doThrow(refused).when(sap).upsert(ENTITIES);

        assertThatThrownBy(() -> export.send(SALMA)).isSameAs(refused);

        ArgumentCaptor<SyncReport> report = ArgumentCaptor.forClass(SyncReport.class);
        verify(logs).fail(eq(3L), report.capture(), eq("Refused by SAP"));
        assertThat(report.getValue().errors())
                .containsExactly(new SyncReport.Error("E002", "Upsert refused by SAP: EmpJob: Invalid department FIN"));
    }

    @Test
    void send_shouldRefuseAVersionItDoesNotRead_beforeCallingSap() {
        EmployeeCreated version2 = new EmployeeCreated(2, "E002", "s@example.com", "Salma", "Idrissi",
                LocalDate.of(2024, 3, 1), "Comptable", "FIN", null);

        assertThatThrownBy(() -> export.send(version2))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Unsupported version 2 of employee.created");
        verifyNoInteractions(sap, logs);
    }

    @Test
    void send_shouldRefuseAnEventWithoutWhatSapNeeds() {
        EmployeeCreated noDepartment = new EmployeeCreated(1, "E002", "s@example.com", "Salma", "Idrissi",
                LocalDate.of(2024, 3, 1), "Comptable", null, null);

        assertThatThrownBy(() -> export.send(noDepartment))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("misses a field SAP needs");
        verifyNoInteractions(sap, logs);
    }

    private SyncReport finished(Long id) {
        ArgumentCaptor<SyncReport> report = ArgumentCaptor.forClass(SyncReport.class);
        verify(logs).finish(eq(id), report.capture());
        return report.getValue();
    }
}
