package com.monssef.hrservice.attendance;

import com.monssef.hrservice.attendance.dto.AttendanceDayDTO;
import com.monssef.hrservice.attendance.dto.AttendanceSummaryDTO;
import com.monssef.hrservice.attendance.dto.AvailabilityDTO;
import com.monssef.hrservice.auth.CurrentUser;
import com.monssef.hrservice.auth.JwtService;
import com.monssef.hrservice.config.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Routes, parameters and roles of the attendance endpoints; the rules on the days are AttendanceService's
@WebMvcTest(AttendanceController.class)
@Import(SecurityConfig.class)
class AttendanceControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AttendanceService service;

    @MockitoBean
    private JwtService jwtService; // required by SecurityConfig (JWT filter)

    private final CurrentUser asManager = new CurrentUser("manager@example.com", false);

    @Test
    @WithMockUser(username = "amina@example.com", roles = "EMPLOYEE")
    void checkIn_shouldReturn201_forTheCaller() throws Exception {
        when(service.checkIn("amina@example.com")).thenReturn(AttendanceDayDTO.builder()
                .date(LocalDate.of(2026, 12, 8)).status(AttendanceStatus.LATE).lateMinutes(25).build());

        mockMvc.perform(post("/api/hr/attendance/check-in"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.date").value("2026-12-08"))
                .andExpect(jsonPath("$.status").value("LATE"))
                .andExpect(jsonPath("$.lateMinutes").value(25));
    }

    @Test
    @WithMockUser(username = "amina@example.com", roles = "EMPLOYEE")
    void checkOut_shouldReturn200_forTheCaller() throws Exception {
        when(service.checkOut("amina@example.com")).thenReturn(AttendanceDayDTO.builder()
                .status(AttendanceStatus.PRESENT).workedMinutes(480).overtimeMinutes(0).build());

        mockMvc.perform(post("/api/hr/attendance/check-out"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workedMinutes").value(480));
    }

    @Test
    @WithMockUser(roles = "USER")
    void checkIn_shouldReturn403_forAShopAccount() throws Exception {
        mockMvc.perform(post("/api/hr/attendance/check-in"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(service);
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void checkOut_shouldReturn403_forThePlatformAdmin() throws Exception {
        mockMvc.perform(post("/api/hr/attendance/check-out"))
                .andExpect(status().isForbidden());
    }

    @Test
    void checkIn_shouldReturn401_withoutAToken() throws Exception {
        mockMvc.perform(post("/api/hr/attendance/check-in"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(username = "amina@example.com", roles = "EMPLOYEE")
    void findMine_shouldPassTheDates() throws Exception {
        when(service.findMine("amina@example.com", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)))
                .thenReturn(List.of(AttendanceDayDTO.builder().date(LocalDate.of(2026, 12, 4))
                        .status(AttendanceStatus.ABSENT).build()));

        mockMvc.perform(get("/api/hr/employees/me/attendance").param("from", "2026-12-01").param("to", "2026-12-31"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("ABSENT"))
                .andExpect(jsonPath("$[0].checkIn").doesNotExist());
    }

    @Test
    @WithMockUser(roles = "EMPLOYEE")
    void findMine_shouldReturn400_onADateThatDoesNotParse() throws Exception {
        mockMvc.perform(get("/api/hr/employees/me/attendance").param("from", "01/12/2026"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(service);
    }

    @Test
    @WithMockUser(username = "amina@example.com", roles = "EMPLOYEE")
    void anEmployee_shouldNotReadTheDaysOfAnother() throws Exception {
        mockMvc.perform(get("/api/hr/employees/7/attendance"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/hr/employees/7/attendance/summary"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/hr/employees/7/availability"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(service);
    }

    @Test
    @WithMockUser(username = "manager@example.com", roles = "MANAGER")
    void findByEmployee_shouldPassTheViewer() throws Exception {
        mockMvc.perform(get("/api/hr/employees/4/attendance"))
                .andExpect(status().isOk());

        verify(service).findByEmployee(asManager, 4L, null, null);
    }

    @Test
    @WithMockUser(username = "amina@example.com", roles = "EMPLOYEE")
    void summarizeMine_shouldReadTheMonth() throws Exception {
        when(service.summarizeMine("amina@example.com", YearMonth.of(2026, 11)))
                .thenReturn(AttendanceSummaryDTO.builder().month("2026-11").workingDays(20).absentDays(1).build());

        mockMvc.perform(get("/api/hr/employees/me/attendance/summary").param("month", "2026-11"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.month").value("2026-11"))
                .andExpect(jsonPath("$.workingDays").value(20));
    }

    @Test
    @WithMockUser(roles = "EMPLOYEE")
    void summarizeMine_shouldReturn400_onAMonthThatDoesNotParse() throws Exception {
        mockMvc.perform(get("/api/hr/employees/me/attendance/summary").param("month", "2026-13"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(service);
    }

    @Test
    @WithMockUser(username = "hr@example.com", roles = "HR_ADMIN")
    void summarizeByEmployee_shouldBeTheCurrentMonth_withoutOne() throws Exception {
        mockMvc.perform(get("/api/hr/employees/4/attendance/summary"))
                .andExpect(status().isOk());

        verify(service).summarizeByEmployee(new CurrentUser("hr@example.com", true), 4L, null);
    }

    @Test
    @WithMockUser(username = "manager@example.com", roles = "MANAGER")
    void availability_shouldPassTheDate() throws Exception {
        when(service.availability(asManager, 4L, LocalDate.of(2026, 12, 8)))
                .thenReturn(new AvailabilityDTO(4L, LocalDate.of(2026, 12, 8), true, AvailabilityReason.PRESENT));

        mockMvc.perform(get("/api/hr/employees/4/availability").param("date", "2026-12-08"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(true))
                .andExpect(jsonPath("$.reason").value("PRESENT"));
    }
}
