package com.monssef.hrsyncservice.synclog;

import com.monssef.hrsyncservice.auth.JwtService;
import com.monssef.hrsyncservice.config.SecurityConfig;
import com.monssef.hrsyncservice.sync.EmployeeImport;
import com.monssef.hrsyncservice.synclog.dto.SyncLogDTO;
import com.monssef.hrsyncservice.synclog.dto.SyncLogSummaryDTO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Routes and roles of /api/sync; what an import does is EmployeeImport's
@WebMvcTest(SyncController.class)
@Import(SecurityConfig.class)
class SyncControllerTest {

    private static final Instant STARTED = Instant.parse("2026-12-11T09:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private EmployeeImport employeeImport;

    @MockitoBean
    private SyncLogService logs;

    @MockitoBean
    private JwtService jwtService; // required by SecurityConfig (JWT filter)

    @Test
    @WithMockUser(username = "admin@example.com", roles = "HR_ADMIN")
    void startImport_shouldAnswer202_withTheRunningLine_andWhereToFollowIt() throws Exception {
        when(employeeImport.start(SyncTrigger.MANUAL, "admin@example.com")).thenReturn(7L);
        when(logs.find(7L)).thenReturn(new SyncLogDTO(7L, SyncDirection.SAP_TO_HR, SyncTrigger.MANUAL,
                "admin@example.com", SyncStatus.RUNNING, STARTED, null, 0, 0, 0, 0, 0, 0, 0, null, List.of()));

        mockMvc.perform(post("/api/sync/import"))
                .andExpect(status().isAccepted())
                .andExpect(header().string("Location", "/api/sync/logs/7"))
                .andExpect(jsonPath("$.id").value(7))
                .andExpect(jsonPath("$.status").value("RUNNING"))
                .andExpect(jsonPath("$.triggeredBy").value("admin@example.com"));
    }

    @Test
    @WithMockUser(username = "admin@example.com", roles = "HR_ADMIN")
    void startImport_shouldAnswer409_whileAnImportIsRunning() throws Exception {
        when(employeeImport.start(SyncTrigger.MANUAL, "admin@example.com"))
                .thenThrow(new ResponseStatusException(HttpStatus.CONFLICT, "An import is already running"));

        mockMvc.perform(post("/api/sync/import"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("An import is already running"));
    }

    @Test
    @WithMockUser(roles = "HR_ADMIN")
    void search_shouldFilter_andSortTheMostRecentFirstByDefault() throws Exception {
        Pageable expected = PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "startedAt"));
        Page<SyncLogSummaryDTO> page = new PageImpl<>(List.of(new SyncLogSummaryDTO(7L, SyncDirection.SAP_TO_HR,
                SyncTrigger.SCHEDULED, null, SyncStatus.PARTIAL, STARTED, STARTED.plusSeconds(60), 3, 1, 1, 0, 0, 0, 1,
                null)), expected, 1);
        when(logs.search(eq(SyncDirection.SAP_TO_HR), eq(SyncStatus.PARTIAL), eq(expected))).thenReturn(page);

        mockMvc.perform(get("/api/sync/logs").param("direction", "SAP_TO_HR").param("status", "PARTIAL"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(7))
                .andExpect(jsonPath("$.content[0].failed").value(1))
                .andExpect(jsonPath("$.page.totalElements").value(1));
    }

    @Test
    @WithMockUser(roles = "HR_ADMIN")
    void find_shouldGiveTheErrors() throws Exception {
        when(logs.find(7L)).thenReturn(new SyncLogDTO(7L, SyncDirection.SAP_TO_HR, SyncTrigger.SCHEDULED, null,
                SyncStatus.PARTIAL, STARTED, STARTED.plusSeconds(60), 2, 1, 0, 0, 0, 0, 1, null,
                List.of(new SyncLogDTO.SyncErrorDTO("E002", "Manager E009 is not known yet"))));

        mockMvc.perform(get("/api/sync/logs/7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.errors[0].employeeNumber").value("E002"))
                .andExpect(jsonPath("$.errors[0].message").value("Manager E009 is not known yet"));
    }

    @Test
    @WithMockUser(roles = "MANAGER")
    void everyRoute_shouldBeForbidden_toAnyoneButHrAdmin() throws Exception {
        mockMvc.perform(post("/api/sync/import")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/sync/logs")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/sync/logs/7")).andExpect(status().isForbidden());

        verifyNoInteractions(employeeImport, logs);
    }

    @Test
    void everyRoute_shouldNeedAToken() throws Exception {
        mockMvc.perform(post("/api/sync/import")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/sync/logs")).andExpect(status().isUnauthorized());

        verifyNoInteractions(employeeImport, logs);
    }

    @Test
    @WithMockUser(roles = "HR_ADMIN")
    void search_shouldRefuseAnUnknownStatus() throws Exception {
        mockMvc.perform(get("/api/sync/logs").param("status", "DONE")).andExpect(status().isBadRequest());

        verify(logs, org.mockito.Mockito.never()).search(any(), any(), any());
    }
}
