package com.monssef.hrservice.attendance;

import com.monssef.hrservice.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Check-in, check-out and the days they make, on a real PostgreSQL with the rules and calendar of application.yml
 * (09:00, 10 minutes of tolerance, 8 hours, 1 hour of break past 6 hours). The clock is stopped in February 2030,
 * where the calendar has no holiday: Friday 1st, then four full weeks.
 */
class AttendanceIT extends IntegrationTest {

    private static final long ANNUAL = 1; // V6

    private long amina;

    @BeforeEach
    void setUpTeam() throws Exception {
        long position = createPosition(createDepartment("FIN", "Finance"), "Accountant");
        long manager = createEmployee("E-1", "manager@example.com", position, null);
        amina = createEmployee("E-2", "amina@example.com", position, manager);
        createEmployee("E-3", "other@example.com", position, null);
    }

    @Test
    void aDay_late_thenCheckedOut_shouldShowInTheHistoryAndTheSummary() throws Exception {
        clock.setTo("2030-02-05T09:25:00"); // Tuesday
        mockMvc.perform(auth(post("/api/hr/attendance/check-in"), amina()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.date").value("2030-02-05"))
                .andExpect(jsonPath("$.status").value("LATE"))
                .andExpect(jsonPath("$.lateMinutes").value(25));
        availability(manager(), "2030-02-05")
                .andExpect(jsonPath("$.available").value(true))
                .andExpect(jsonPath("$.reason").value("PRESENT"));

        clock.setTo("2030-02-05T18:30:00");
        mockMvc.perform(auth(post("/api/hr/attendance/check-out"), amina()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workedMinutes").value(485)) // 9 h 05 less the hour of break
                .andExpect(jsonPath("$.overtimeMinutes").value(5));
        availability(manager(), "2030-02-05").andExpect(jsonPath("$.reason").value("CHECKED_OUT"));

        clock.setTo("2030-02-06T10:00:00"); // the next day, not checked in yet
        mockMvc.perform(auth(get("/api/hr/employees/me/attendance").param("from", "2030-02-01"), amina()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].date", contains("2030-02-01", "2030-02-04", "2030-02-05")))
                .andExpect(jsonPath("$[*].status", contains("ABSENT", "ABSENT", "LATE")));
        mockMvc.perform(auth(get("/api/hr/employees/{id}/attendance/summary", amina).param("month", "2030-02"),
                        manager()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workingDays").value(20))
                .andExpect(jsonPath("$.presentDays").value(1))
                .andExpect(jsonPath("$.lateDays").value(1))
                .andExpect(jsonPath("$.lateMinutes").value(25))
                .andExpect(jsonPath("$.absentDays").value(2))
                .andExpect(jsonPath("$.workedMinutes").value(485))
                .andExpect(jsonPath("$.overtimeMinutes").value(5))
                .andExpect(jsonPath("$.missingCheckOuts").value(0));
        assertThat(jdbcTemplate.queryForObject("SELECT worked_minutes FROM attendances", Integer.class))
                .isEqualTo(485);
    }

    @Test
    void checkInAndOut_shouldHappenOnceADay() throws Exception {
        clock.setTo("2030-02-05T08:55:00");
        mockMvc.perform(auth(post("/api/hr/attendance/check-out"), amina()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("You have not checked in today"));
        mockMvc.perform(auth(post("/api/hr/attendance/check-in"), amina()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PRESENT"));

        clock.setTo("2030-02-05T13:00:00");
        mockMvc.perform(auth(post("/api/hr/attendance/check-in"), amina()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("You already checked in today at 08:55"));
        mockMvc.perform(auth(post("/api/hr/attendance/check-out"), amina())).andExpect(status().isOk());
        mockMvc.perform(auth(post("/api/hr/attendance/check-out"), amina()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("You already checked out today at 13:00"));
    }

    @Test
    void anApprovedLeave_shouldRefuseTheCheckIn_andShowInTheDays() throws Exception {
        clock.setTo("2030-02-06T10:00:00");
        // Monday 11 and Tuesday 12 February
        long leave = create(amina(), "/api/hr/leave-requests",
                Map.of("leaveTypeId", ANNUAL, "startDate", "2030-02-11", "endDate", "2030-02-12"));
        mockMvc.perform(auth(post("/api/hr/leave-requests/{id}/approve", leave), manager()))
                .andExpect(status().isOk());

        clock.setTo("2030-02-11T09:00:00");
        mockMvc.perform(auth(post("/api/hr/attendance/check-in"), amina()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("You are on leave today"));
        availability(manager(), null).andExpect(jsonPath("$.reason").value("ON_LEAVE"));

        clock.setTo("2030-02-13T12:00:00");
        mockMvc.perform(auth(get("/api/hr/employees/{id}/attendance", amina)
                        .param("from", "2030-02-11").param("to", "2030-02-12"), hrAdminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].status", contains("ON_LEAVE", "ON_LEAVE")));
    }

    @Test
    void theDaysOfAnEmployee_shouldStayWithinTheTeamOfAManager() throws Exception {
        clock.setTo("2030-02-05T12:00:00");

        availability(token("other@example.com", "MANAGER"), null).andExpect(status().isNotFound());
        mockMvc.perform(auth(get("/api/hr/employees/{id}/attendance/summary", amina),
                        token("other@example.com", "MANAGER")))
                .andExpect(status().isNotFound());
        availability(manager(), "2030-02-06")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Presence is only known up to today (2030-02-05)"));
    }

    private ResultActions availability(String token, String date) throws Exception {
        var request = get("/api/hr/employees/{id}/availability", amina);
        if (date != null) {
            request.param("date", date);
        }
        return mockMvc.perform(auth(request, token));
    }

    private long create(String token, String url, Map<String, Object> body) throws Exception {
        MvcResult result = mockMvc.perform(auth(json(post(url), body), token))
                .andExpect(status().isCreated())
                .andReturn();
        return body(result).get("id").asLong();
    }

    private String amina() {
        return token("amina@example.com", "EMPLOYEE");
    }

    private String manager() {
        return token("manager@example.com", "MANAGER");
    }
}
