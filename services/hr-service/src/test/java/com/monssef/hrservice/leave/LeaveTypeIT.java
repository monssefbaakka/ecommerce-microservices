package com.monssef.hrservice.leave;

import com.monssef.hrservice.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import java.util.HashMap;
import java.util.Map;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The kinds of leave on a real PostgreSQL: the ones V6 inserts, then created and changed by HR_ADMIN
class LeaveTypeIT extends IntegrationTest {

    @Test
    void anyEmployee_shouldReadTheUsualTypesSortedByName() throws Exception {
        mockMvc.perform(auth(get("/api/hr/leave-types"), employeeToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].code", contains("ANNUAL", "MATERNITY", "SICK", "UNPAID")))
                .andExpect(jsonPath("$[0].annualDays").value(18))
                .andExpect(jsonPath("$[2].annualDays").value(nullValue()));
    }

    @Test
    void hrAdmin_shouldCreateAndChangeAType() throws Exception {
        MvcResult created = mockMvc.perform(auth(json(post("/api/hr/leave-types"),
                        Map.of("code", "paternity", "name", "Congé de paternité", "annualDays", 15)), hrAdminToken()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("PATERNITY"))
                .andReturn();
        long id = body(created).get("id").asLong();

        Map<String, Object> noAllowance = new HashMap<>(Map.of("code", "PATERNITY", "name", "Congé de paternité"));
        mockMvc.perform(auth(json(put("/api/hr/leave-types/{id}", id), noAllowance), hrAdminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.annualDays").value(nullValue()));
    }

    @Test
    void create_shouldReturn409_whenTheNameIsTakenWhateverItsCase() throws Exception {
        mockMvc.perform(auth(json(post("/api/hr/leave-types"),
                        Map.of("code", "OTHER", "name", "CONGÉ ANNUEL", "annualDays", 10)), hrAdminToken()))
                .andExpect(status().isConflict());
    }

    @Test
    void create_shouldReturn403_forAnEmployee() throws Exception {
        mockMvc.perform(auth(json(post("/api/hr/leave-types"),
                        Map.of("code", "OTHER", "name", "Other", "annualDays", 10)), employeeToken()))
                .andExpect(status().isForbidden());
    }
}
