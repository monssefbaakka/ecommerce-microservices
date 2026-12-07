package com.monssef.hrservice.department;

import com.monssef.hrservice.support.IntegrationTest;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Departments and positions: HR_ADMIN writes, every employee reads, constraints checked by PostgreSQL
class OrganizationIT extends IntegrationTest {

    @Test
    void departmentsAndPositions_shouldBeReadableByAnyEmployee() throws Exception {
        long finance = createDepartment("fin", "Finance");
        long it = createDepartment("IT", "Information technology");
        createPosition(finance, "Accountant");
        createPosition(it, "Developer");
        createPosition(finance, "Controller");

        mockMvc.perform(auth(get("/api/hr/departments"), employeeToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].code", contains("FIN", "IT"))); // sorted by name, code in upper case

        mockMvc.perform(auth(get("/api/hr/positions").param("departmentId", String.valueOf(finance)), employeeToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].title", contains("Accountant", "Controller")))
                .andExpect(jsonPath("$[0].departmentName").value("Finance"));
    }

    @Test
    void createDepartment_shouldReturn409_whenTheNameIsTakenWithAnotherCase() throws Exception {
        createDepartment("FIN", "Finance");

        mockMvc.perform(auth(json(post("/api/hr/departments"), Map.of("code", "FIN2", "name", "FINANCE")), hrAdminToken()))
                .andExpect(status().isConflict());
    }

    @Test
    void createPosition_shouldAllowTheSameTitleInAnotherDepartment() throws Exception {
        long finance = createDepartment("FIN", "Finance");
        long it = createDepartment("IT", "IT");
        createPosition(finance, "Manager");

        createPosition(it, "Manager");
        mockMvc.perform(auth(json(post("/api/hr/positions"), Map.of("title", "MANAGER", "departmentId", finance)),
                        hrAdminToken()))
                .andExpect(status().isConflict());
    }

    @Test
    void movingAPosition_shouldMoveTheEmployeesWhoHoldIt() throws Exception {
        long finance = createDepartment("FIN", "Finance");
        long it = createDepartment("IT", "IT");
        long analyst = createPosition(finance, "Analyst");
        long employee = createEmployee("E-1", "amina@example.com", analyst, null);

        mockMvc.perform(auth(json(put("/api/hr/positions/{id}", analyst), Map.of("title", "Analyst", "departmentId", it)),
                        hrAdminToken()))
                .andExpect(status().isOk());

        mockMvc.perform(auth(get("/api/hr/employees/{id}", employee), hrAdminToken()))
                .andExpect(jsonPath("$.departmentId").value(it))
                .andExpect(jsonPath("$.departmentName").value("IT"));
    }

    @Test
    void delete_shouldReturn409_whileTheDepartmentHasPositionsOrThePositionHasEmployees() throws Exception {
        long finance = createDepartment("FIN", "Finance");
        long accountant = createPosition(finance, "Accountant");
        createEmployee("E-1", "amina@example.com", accountant, null);

        mockMvc.perform(auth(delete("/api/hr/departments/{id}", finance), hrAdminToken()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Department still has positions"));
        mockMvc.perform(auth(delete("/api/hr/positions/{id}", accountant), hrAdminToken()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Position is still held by employees"));
    }

    @Test
    void delete_shouldRemoveAnEmptyDepartment() throws Exception {
        long finance = createDepartment("FIN", "Finance");

        mockMvc.perform(auth(delete("/api/hr/departments/{id}", finance), hrAdminToken()))
                .andExpect(status().isNoContent());
        mockMvc.perform(auth(get("/api/hr/departments/{id}", finance), hrAdminToken()))
                .andExpect(status().isNotFound());
    }

    @Test
    void organization_shouldBeClosedToShopAccounts() throws Exception {
        mockMvc.perform(auth(get("/api/hr/departments"), userToken()))
                .andExpect(status().isForbidden());
        mockMvc.perform(auth(get("/api/hr/departments"), adminToken()))
                .andExpect(status().isForbidden());
    }
}
