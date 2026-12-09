package com.monssef.hrservice.employee;

import com.monssef.hrservice.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Employee records: who sees which one, the search, and the hierarchy, on a real PostgreSQL
class EmployeeIT extends IntegrationTest {

    private long finance;
    private long it;
    private long accountant;
    private long developer;

    @BeforeEach
    void setUpOrganization() throws Exception {
        finance = createDepartment("FIN", "Finance");
        it = createDepartment("IT", "IT");
        accountant = createPosition(finance, "Accountant");
        developer = createPosition(it, "Developer");
    }

    @Test
    void me_shouldGiveTheRecordOfTheCallersAccount() throws Exception {
        long id = createEmployee("E-1", "amina@example.com", accountant, null);

        mockMvc.perform(auth(get("/api/hr/employees/me"), token("AMINA@example.com", "EMPLOYEE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.hireDate").value("2024-01-01"))
                .andExpect(jsonPath("$.positionTitle").value("Accountant"))
                .andExpect(jsonPath("$.departmentName").value("Finance"));
    }

    @Test
    void me_shouldReturn404_whenTheAccountHasNoRecord() throws Exception {
        mockMvc.perform(auth(get("/api/hr/employees/me"), employeeToken()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("No employee record for account employee@example.com"));
    }

    @Test
    void aManager_shouldOnlySeeTheirDirectReports() throws Exception {
        long manager = createEmployee("E-1", "manager@example.com", accountant, null);
        long report = createEmployee("E-2", "report@example.com", accountant, manager);
        long indirect = createEmployee("E-3", "indirect@example.com", accountant, report);
        long stranger = createEmployee("E-4", "stranger@example.com", developer, null);
        String managerToken = token("manager@example.com", "MANAGER");

        mockMvc.perform(auth(get("/api/hr/employees"), managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id", contains((int) report)))
                .andExpect(jsonPath("$.content[0].managerName").value("First E-1 Last E-1"));
        mockMvc.perform(auth(get("/api/hr/employees/{id}", report), managerToken))
                .andExpect(status().isOk());
        mockMvc.perform(auth(get("/api/hr/employees/{id}", indirect), managerToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(auth(get("/api/hr/employees/{id}", stranger), managerToken))
                .andExpect(status().isNotFound());
        // An employee does not list anybody, not even with the MANAGER's ids
        mockMvc.perform(auth(get("/api/hr/employees/{id}", report), token("report@example.com", "EMPLOYEE")))
                .andExpect(status().isForbidden());
    }

    @Test
    void search_shouldFilterByDepartmentStatusAndTextAndPage() throws Exception {
        createEmployee("E-1", "a@example.com", accountant, null);
        createEmployee("E-2", "b@example.com", accountant, null);
        createEmployee("D-3", "c@example.com", developer, null);
        long leaver = createEmployee("E-4", "d@example.com", accountant, null);
        mockMvc.perform(auth(json(post("/api/hr/employees/{id}/termination", leaver),
                        Map.of("terminationDate", "2025-06-30")), hrAdminToken()))
                .andExpect(status().isOk());

        mockMvc.perform(auth(get("/api/hr/employees").param("departmentId", String.valueOf(finance))
                        .param("status", "ACTIVE"), hrAdminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].employeeNumber", contains("E-1", "E-2")));

        mockMvc.perform(auth(get("/api/hr/employees").param("search", "d-3"), hrAdminToken()))
                .andExpect(jsonPath("$.content[*].employeeNumber", contains("D-3")));

        mockMvc.perform(auth(get("/api/hr/employees").param("status", "TERMINATED"), hrAdminToken()))
                .andExpect(jsonPath("$.content[*].id", contains((int) leaver)))
                .andExpect(jsonPath("$.content[0].terminationDate").value("2025-06-30"));

        mockMvc.perform(auth(get("/api/hr/employees").param("size", "2").param("sort", "employeeNumber,desc"),
                        hrAdminToken()))
                .andExpect(jsonPath("$.content[*].employeeNumber", contains("E-4", "E-2")))
                .andExpect(jsonPath("$.page.totalElements").value(4))
                .andExpect(jsonPath("$.page.totalPages").value(2));
    }

    @Test
    void search_shouldReturn400_onAnUnknownSortOrStatus() throws Exception {
        mockMvc.perform(auth(get("/api/hr/employees").param("sort", "salary"), hrAdminToken()))
                .andExpect(status().isBadRequest());
        mockMvc.perform(auth(get("/api/hr/employees").param("status", "RETIRED"), hrAdminToken()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void create_shouldKeepTheDependents_upTo20() throws Exception {
        Map<String, Object> request = new java.util.HashMap<>(Map.of(
                "employeeNumber", "E-1", "firstName", "A", "lastName", "B", "email", "amina@example.com",
                "hireDate", "2024-01-01", "positionId", accountant, "dependents", 21));
        mockMvc.perform(auth(json(post("/api/hr/employees"), request), hrAdminToken()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("dependents"));

        request.put("dependents", 2);
        mockMvc.perform(auth(json(post("/api/hr/employees"), request), hrAdminToken()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.dependents").value(2));
    }

    @Test
    void create_shouldReturn409_whenTheEmailIsTakenWithAnotherCase() throws Exception {
        createEmployee("E-1", "amina@example.com", accountant, null);

        mockMvc.perform(auth(json(post("/api/hr/employees"), Map.of(
                        "employeeNumber", "E-2", "firstName", "A", "lastName", "B", "email", "Amina@Example.com",
                        "hireDate", "2024-01-01", "positionId", accountant)), hrAdminToken()))
                .andExpect(status().isConflict());
    }

    @Test
    void update_shouldRefuseALoopInTheHierarchy() throws Exception {
        long ceo = createEmployee("E-1", "ceo@example.com", accountant, null);
        long director = createEmployee("E-2", "director@example.com", accountant, ceo);
        long analyst = createEmployee("E-3", "analyst@example.com", accountant, director);

        // The ceo cannot report to the analyst, two levels below them
        mockMvc.perform(auth(json(put("/api/hr/employees/{id}", ceo), Map.of(
                        "employeeNumber", "E-1", "firstName", "C", "lastName", "E", "email", "ceo@example.com",
                        "hireDate", "2024-01-01", "positionId", accountant, "managerId", analyst)), hrAdminToken()))
                .andExpect(status().isConflict());
    }

    @Test
    void terminate_shouldBeRefusedWhileTheEmployeeManagesSomeone() throws Exception {
        long manager = createEmployee("E-1", "manager@example.com", accountant, null);
        long report = createEmployee("E-2", "report@example.com", accountant, manager);

        mockMvc.perform(auth(json(post("/api/hr/employees/{id}/termination", manager),
                        Map.of("terminationDate", "2025-06-30")), hrAdminToken()))
                .andExpect(status().isConflict());

        // Once the report has another manager, the manager can leave, and cannot be edited any more
        mockMvc.perform(auth(json(put("/api/hr/employees/{id}", report), Map.of(
                        "employeeNumber", "E-2", "firstName", "R", "lastName", "E", "email", "report@example.com",
                        "hireDate", "2024-01-01", "positionId", accountant)), hrAdminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.managerId").value(nullValue()));
        mockMvc.perform(auth(json(post("/api/hr/employees/{id}/termination", manager),
                        Map.of("terminationDate", "2025-06-30")), hrAdminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("TERMINATED"));
        mockMvc.perform(auth(json(put("/api/hr/employees/{id}", manager), Map.of(
                        "employeeNumber", "E-1", "firstName", "M", "lastName", "E", "email", "manager@example.com",
                        "hireDate", "2024-01-01", "positionId", accountant)), hrAdminToken()))
                .andExpect(status().isConflict());
    }
}
