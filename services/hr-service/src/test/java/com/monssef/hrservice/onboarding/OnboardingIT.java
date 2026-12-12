package com.monssef.hrservice.onboarding;

import com.monssef.hrservice.employee.EmployeeEvents;
import com.monssef.hrservice.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Onboarding and offboarding on a real PostgreSQL, with the checklists of application.yml (6 tasks to arrive, 5 to
 * leave). The employees are hired on 2024-01-01 (IntegrationTest.createEmployee).
 */
class OnboardingIT extends IntegrationTest {

    private long manager;
    private long amina;
    private long otherManager;

    @BeforeEach
    void setUpTeam() throws Exception {
        long position = createPosition(createDepartment("FIN", "Finance"), "Accountant");
        manager = createEmployee("E-1", "manager@example.com", position, null);
        amina = createEmployee("E-2", "amina@example.com", position, manager);
        otherManager = createEmployee("E-3", "other@example.com", position, null);
    }

    @Test
    void creatingAnEmployee_shouldMakeTheirOnboardingChecklist_dueFromTheHireDate() throws Exception {
        mockMvc.perform(auth(get("/api/hr/employees/{id}/tasks", amina), hrAdminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(6)))
                .andExpect(jsonPath("$[*].type", everyItem(is("ONBOARDING"))))
                .andExpect(jsonPath("$[0].label").value("Préparer le contrat de travail et le faire signer"))
                .andExpect(jsonPath("$[0].dueDate").value("2023-12-29")) // 3 days before the hire date
                .andExpect(jsonPath("$[5].label").value("Faire le point de fin de période d'essai"))
                .andExpect(jsonPath("$[5].dueDate").value("2024-03-31"))
                .andExpect(jsonPath("$[0].done").value(false));
    }

    @Test
    void creatingAnEmployee_shouldWriteEmployeeCreated_inVersion1() throws Exception {
        JsonNode event = lastEvent(EmployeeEvents.CREATED);

        assertThat(event.get("eventVersion").asInt()).isEqualTo(1);
        assertThat(event.get("employeeId").asLong()).isEqualTo(otherManager);
        assertThat(event.get("employeeNumber").asString()).isEqualTo("E-3");
        assertThat(event.get("employeeEmail").asString()).isEqualTo("other@example.com");
        assertThat(event.get("hireDate").asString()).isEqualTo("2024-01-01");
        assertThat(event.get("departmentName").asString()).isEqualTo("Finance");
        assertThat(event.get("managerId").isNull()).isTrue();
        assertThat(event.get("departmentCode").asString()).isEqualTo("FIN");
        assertThat(event.get("managerEmployeeNumber").isNull()).isTrue();
        assertThat(event.propertyNames()).doesNotContain("phone", "dependents", "grossMonthlySalary");
        assertThat(eventTypes()).containsExactly(EmployeeEvents.CREATED, EmployeeEvents.CREATED, EmployeeEvents.CREATED);
    }

    @Test
    void theManager_shouldTickTheTasksOfTheirTeam_andTheEmployeeReadThem() throws Exception {
        long taskId = firstTask(amina);

        mockMvc.perform(auth(json(patch("/api/hr/employees/{id}/tasks/{taskId}", amina, taskId), Map.of("done", true)),
                        token("manager@example.com", "MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.done").value(true))
                .andExpect(jsonPath("$.doneBy").value("manager@example.com"));

        mockMvc.perform(auth(get("/api/hr/employees/me/tasks"), token("amina@example.com", "EMPLOYEE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(taskId))
                .andExpect(jsonPath("$[0].done").value(true));
        // Untick: done again later
        mockMvc.perform(auth(json(patch("/api/hr/employees/{id}/tasks/{taskId}", amina, taskId), Map.of("done", false)),
                        hrAdminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.done").value(false))
                .andExpect(jsonPath("$.doneBy").doesNotExist());
    }

    @Test
    void theTasks_shouldOnlyBeTickedByHrAdminAndTheDirectManager() throws Exception {
        long taskId = firstTask(amina);

        // The employee themselves: not their role
        mockMvc.perform(auth(json(patch("/api/hr/employees/{id}/tasks/{taskId}", amina, taskId), Map.of("done", true)),
                        token("amina@example.com", "EMPLOYEE")))
                .andExpect(status().isForbidden());
        // A manager on their own checklist: they read it, they do not tick it
        long ownTask = firstTask(manager);
        mockMvc.perform(auth(get("/api/hr/employees/{id}/tasks", manager), token("manager@example.com", "MANAGER")))
                .andExpect(status().isOk());
        mockMvc.perform(auth(json(patch("/api/hr/employees/{id}/tasks/{taskId}", manager, ownTask), Map.of("done", true)),
                        token("manager@example.com", "MANAGER")))
                .andExpect(status().isForbidden());
        // Another manager does not even see the employee
        mockMvc.perform(auth(get("/api/hr/employees/{id}/tasks", amina), token("other@example.com", "MANAGER")))
                .andExpect(status().isNotFound());
        // A task of someone else, through this employee
        mockMvc.perform(auth(json(patch("/api/hr/employees/{id}/tasks/{taskId}", amina, ownTask), Map.of("done", true)),
                        hrAdminToken()))
                .andExpect(status().isNotFound());
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM onboarding_tasks WHERE done", Integer.class))
                .isZero();
    }

    @Test
    void terminatingAnEmployee_shouldMakeTheirOffboardingChecklist_andWriteEmployeeTerminated() throws Exception {
        mockMvc.perform(auth(json(post("/api/hr/employees/{id}/termination", amina),
                        Map.of("terminationDate", "2030-06-30")), hrAdminToken()))
                .andExpect(status().isOk());

        mockMvc.perform(auth(get("/api/hr/employees/{id}/tasks", amina).param("type", "OFFBOARDING"),
                        token("manager@example.com", "MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(5)))
                .andExpect(jsonPath("$[0].label").value("Planifier l'entretien de sortie"))
                .andExpect(jsonPath("$[0].dueDate").value("2030-06-25"))
                .andExpect(jsonPath("$[1].dueDate").value("2030-06-30"));
        // Both checklists, the onboarding first
        mockMvc.perform(auth(get("/api/hr/employees/{id}/tasks", amina), hrAdminToken()))
                .andExpect(jsonPath("$", hasSize(11)))
                .andExpect(jsonPath("$[0].type").value("ONBOARDING"))
                .andExpect(jsonPath("$[10].type").value("OFFBOARDING"));

        JsonNode event = lastEvent(EmployeeEvents.TERMINATED);
        assertThat(event.get("eventVersion").asInt()).isEqualTo(1);
        assertThat(event.get("employeeId").asLong()).isEqualTo(amina);
        assertThat(event.get("employeeEmail").asString()).isEqualTo("amina@example.com");
        assertThat(event.get("terminationDate").asString()).isEqualTo("2030-06-30");
    }

    @Test
    void aRefusedTermination_shouldMakeNoChecklistNorEvent() throws Exception {
        // The manager still manages Amina
        mockMvc.perform(auth(json(post("/api/hr/employees/{id}/termination", manager),
                        Map.of("terminationDate", "2030-06-30")), hrAdminToken()))
                .andExpect(status().isConflict());

        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM onboarding_tasks WHERE type = 'OFFBOARDING'",
                Integer.class)).isZero();
        assertThat(eventTypes()).doesNotContain(EmployeeEvents.TERMINATED);
    }

    private long firstTask(long employeeId) throws Exception {
        MvcResult result = mockMvc.perform(auth(get("/api/hr/employees/{id}/tasks", employeeId), hrAdminToken()))
                .andExpect(status().isOk())
                .andReturn();
        return body(result).get(0).get("id").asLong();
    }

    private JsonNode lastEvent(String type) throws Exception {
        return objectMapper.readTree(jdbcTemplate.queryForObject(
                "SELECT payload FROM outbox_events WHERE type = ? ORDER BY seq DESC LIMIT 1", String.class, type));
    }

    private List<String> eventTypes() {
        return jdbcTemplate.queryForList("SELECT type FROM outbox_events ORDER BY seq", String.class);
    }
}
