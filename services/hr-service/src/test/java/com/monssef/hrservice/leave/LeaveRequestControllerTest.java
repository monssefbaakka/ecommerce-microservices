package com.monssef.hrservice.leave;

import com.monssef.hrservice.auth.CurrentUser;
import com.monssef.hrservice.auth.JwtService;
import com.monssef.hrservice.config.SecurityConfig;
import com.monssef.hrservice.leave.dto.LeaveRequestCreate;
import com.monssef.hrservice.leave.dto.LeaveRequestDTO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Routes, validation and roles of the leave endpoints; the rules on the data are LeaveRequestService's
@WebMvcTest({LeaveRequestController.class, LeaveBalanceController.class})
@Import(SecurityConfig.class)
class LeaveRequestControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private LeaveRequestService service;

    @MockitoBean
    private LeaveBalanceService balanceService;

    @MockitoBean
    private JwtService jwtService; // required by SecurityConfig (JWT filter)

    @Test
    @WithMockUser(username = "amina@example.com", roles = "EMPLOYEE")
    void create_shouldReturn201WithLocation_forTheCaller() throws Exception {
        when(service.create(eq("amina@example.com"), any(LeaveRequestCreate.class)))
                .thenReturn(LeaveRequestDTO.builder().id(3L).daysCount(4).daysByYear(Map.of(2026, 4))
                        .status(LeaveRequestStatus.PENDING).build());

        mockMvc.perform(post("/api/hr/leave-requests")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(LeaveRequestCreate.builder().leaveTypeId(1L)
                                .startDate(LocalDate.of(2026, 12, 21)).endDate(LocalDate.of(2026, 12, 24)).build())))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/api/hr/leave-requests/3"))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.daysByYear.2026").value(4));
    }

    @Test
    @WithMockUser(roles = "EMPLOYEE")
    void create_shouldReturn400_withoutDates() throws Exception {
        mockMvc.perform(post("/api/hr/leave-requests")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"leaveTypeId\": 1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(2));

        verifyNoInteractions(service);
    }

    @Test
    @WithMockUser(roles = "USER")
    void create_shouldReturn403_forAShopAccount() throws Exception {
        mockMvc.perform(post("/api/hr/leave-requests")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"leaveTypeId\": 1, \"startDate\": \"2026-12-21\", \"endDate\": \"2026-12-24\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "EMPLOYEE")
    void findAll_shouldReturn403_forAnEmployee() throws Exception {
        mockMvc.perform(get("/api/hr/leave-requests"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(service);
    }

    @Test
    @WithMockUser(username = "manager@example.com", roles = "MANAGER")
    void findAll_shouldPassTheFiltersOfAManager() throws Exception {
        when(service.findAll(any(), any(), any(), any())).thenReturn(Page.empty());

        mockMvc.perform(get("/api/hr/leave-requests").param("status", "PENDING"))
                .andExpect(status().isOk());

        verify(service).findAll(eq(new CurrentUser("manager@example.com", false)), isNull(),
                eq(LeaveRequestStatus.PENDING), any());
    }

    @Test
    @WithMockUser(username = "amina@example.com", roles = "EMPLOYEE")
    void findMine_shouldBeOpenToAnyEmployee() throws Exception {
        when(service.findMine(eq("amina@example.com"), isNull(), any())).thenReturn(Page.empty());

        mockMvc.perform(get("/api/hr/employees/me/leave-requests"))
                .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "manager@example.com", roles = "MANAGER")
    void approve_shouldAcceptNoBody() throws Exception {
        when(service.approve(any(), eq(3L), isNull()))
                .thenReturn(LeaveRequestDTO.builder().id(3L).status(LeaveRequestStatus.APPROVED).build());

        mockMvc.perform(post("/api/hr/leave-requests/3/approve"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));
    }

    @Test
    @WithMockUser(username = "manager@example.com", roles = "MANAGER")
    void reject_shouldReturn400_onACommentTooLong() throws Exception {
        mockMvc.perform(post("/api/hr/leave-requests/3/reject")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("comment", "x".repeat(501)))))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(service);
    }

    @Test
    @WithMockUser(username = "amina@example.com", roles = "EMPLOYEE")
    void cancel_shouldBeOpenToAnyEmployee() throws Exception {
        mockMvc.perform(post("/api/hr/leave-requests/3/cancel"))
                .andExpect(status().isOk());

        verify(service).cancel(new CurrentUser("amina@example.com", false), 3L);
    }

    @Test
    @WithMockUser(username = "amina@example.com", roles = "EMPLOYEE")
    void balances_anEmployeeReadsTheirOwnOnly() throws Exception {
        when(balanceService.findMine("amina@example.com", 2027)).thenReturn(List.of());

        mockMvc.perform(get("/api/hr/employees/me/leave-balances").param("year", "2027"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/hr/employees/4/leave-balances"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "hr@example.com", roles = "HR_ADMIN")
    void balances_hrAdminReadsAnEmployees() throws Exception {
        mockMvc.perform(get("/api/hr/employees/4/leave-balances"))
                .andExpect(status().isOk());

        verify(balanceService).findByEmployee(new CurrentUser("hr@example.com", true), 4L, null);
    }
}
