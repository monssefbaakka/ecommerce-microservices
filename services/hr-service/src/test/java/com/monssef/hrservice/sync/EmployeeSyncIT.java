package com.monssef.hrservice.sync;

import com.monssef.hrservice.support.IntegrationTest;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The upsert hr-sync-service calls, on a real PostgreSQL: what a SAP import leaves in hr_db, its checklists and events,
 * and what it refuses without keeping anything.
 */
class EmployeeSyncIT extends IntegrationTest {

    @Test
    void anEmployeeFromSap_shouldBeCreatedWithTheirDepartmentAndPosition_thenUnchanged() throws Exception {
        mockMvc.perform(auth(json(put("/internal/employees/{number}", "E-1"), employee("E-1", null, null)), sync()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.employeeNumber").value("E-1"))
                .andExpect(jsonPath("$.outcome").value("CREATED"));

        assertThat(jdbcTemplate.queryForList("SELECT code, name FROM departments"))
                .containsExactly(Map.of("code", "SALES", "name", "Ventes"));
        assertThat(jdbcTemplate.queryForList("SELECT title FROM positions", String.class)).containsExactly("Commercial");
        assertThat(count("SELECT count(*) FROM onboarding_tasks WHERE type = 'ONBOARDING'")).isEqualTo(6);
        assertThat(eventTypes()).containsExactly("employee.created");

        // The next import gives the same record: nothing changes, no second welcome
        mockMvc.perform(auth(json(put("/internal/employees/{number}", "E-1"), employee("E-1", null, null)), sync()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("UNCHANGED"));
        assertThat(count("SELECT count(*) FROM employees")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM onboarding_tasks")).isEqualTo(6);
        assertThat(eventTypes()).containsExactly("employee.created");
    }

    @Test
    void theManager_shouldBeLinkedByNumber_andAnUnknownOneRefusedWithNothingKept() throws Exception {
        mockMvc.perform(auth(json(put("/internal/employees/{number}", "E-2"), employee("E-2", "E-1", null)), sync()))
                .andExpect(status().isConflict());
        // Refused as a whole: not even the department made for it
        assertThat(count("SELECT count(*) FROM departments")).isZero();
        assertThat(eventTypes()).isEmpty();

        // Once the manager is there, the same call goes through
        mockMvc.perform(auth(json(put("/internal/employees/{number}", "E-1"), employee("E-1", null, null)), sync()))
                .andExpect(status().isOk());
        mockMvc.perform(auth(json(put("/internal/employees/{number}", "E-2"), employee("E-2", "E-1", null)), sync()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("CREATED"));
        assertThat(jdbcTemplate.queryForObject("""
                SELECT m.employee_number FROM employees e JOIN employees m ON m.id = e.manager_id
                WHERE e.employee_number = 'E-2'""", String.class)).isEqualTo("E-1");
    }

    @Test
    void anEmployeeWhoLeftInSap_shouldBeTerminated_withTheirOffboarding() throws Exception {
        mockMvc.perform(auth(json(put("/internal/employees/{number}", "E-1"), employee("E-1", null, null)), sync()))
                .andExpect(status().isOk());

        mockMvc.perform(auth(json(put("/internal/employees/{number}", "E-1"), employee("E-1", null, "2026-12-31")),
                        sync()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("TERMINATED"));

        assertThat(jdbcTemplate.queryForMap("SELECT status, termination_date::text AS date FROM employees"))
                .isEqualTo(Map.of("status", "TERMINATED", "date", "2026-12-31"));
        assertThat(count("SELECT count(*) FROM onboarding_tasks WHERE type = 'OFFBOARDING'")).isEqualTo(5);
        assertThat(eventTypes()).containsExactly("employee.created", "employee.terminated");

        // Unknown and already gone: never created
        mockMvc.perform(auth(json(put("/internal/employees/{number}", "E-9"), employee("E-9", null, "2025-01-31")),
                        sync()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("SKIPPED"))
                .andExpect(jsonPath("$.employeeId").doesNotExist());
        assertThat(count("SELECT count(*) FROM employees")).isEqualTo(1);
    }

    @Test
    void theUpsert_shouldOnlyBeCalledWithAServiceToken() throws Exception {
        mockMvc.perform(auth(json(put("/internal/employees/{number}", "E-1"), employee("E-1", null, null)),
                        hrAdminToken()))
                .andExpect(status().isForbidden());

        assertThat(count("SELECT count(*) FROM employees")).isZero();
    }

    private String sync() {
        return token("hr-sync-service", "SERVICE");
    }

    private Map<String, Object> employee(String number, String managerNumber, String terminationDate) {
        Map<String, Object> request = new HashMap<>(Map.of(
                "firstName", "First " + number,
                "lastName", "Last " + number,
                "email", number.toLowerCase() + "@example.com",
                "hireDate", "2024-01-01",
                "departmentCode", "sales",
                "departmentName", "Ventes",
                "positionTitle", "Commercial"));
        if (managerNumber != null) {
            request.put("managerNumber", managerNumber);
        }
        if (terminationDate != null) {
            request.put("terminationDate", terminationDate);
        }
        return request;
    }

    private int count(String sql) {
        return jdbcTemplate.queryForObject(sql, Integer.class);
    }

    private List<String> eventTypes() {
        return jdbcTemplate.queryForList("SELECT type FROM outbox_events ORDER BY seq", String.class);
    }
}
