package com.monssef.hrservice.sync;

import com.monssef.hrservice.auth.JwtService;
import com.monssef.hrservice.config.SecurityConfig;
import com.monssef.hrservice.sync.dto.EmployeeSyncRequest;
import com.monssef.hrservice.sync.dto.EmployeeSyncResult;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Route, role and validation of the upsert hr-sync-service calls; what it does is EmployeeSyncService's
@WebMvcTest(InternalEmployeeController.class)
@Import(SecurityConfig.class)
class InternalEmployeeControllerTest {

    private static final String BODY = """
            { "firstName": "Amina", "lastName": "Benali", "email": "amina@example.com", "hireDate": "2024-01-01",
              "departmentCode": "FIN", "departmentName": "Finance", "positionTitle": "Accountant",
              "managerNumber": "E-7", "terminationDate": null }
            """;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private EmployeeSyncService service;

    @MockitoBean
    private JwtService jwtService; // required by SecurityConfig (JWT filter)

    @Test
    @WithMockUser(username = "hr-sync-service", roles = "SERVICE")
    void upsert_shouldPassTheNumberAndTheBody_andReturnTheOutcome() throws Exception {
        when(service.upsert(eq("E-42"), any())).thenReturn(new EmployeeSyncResult(42L, "E-42", SyncOutcome.CREATED));

        mockMvc.perform(put("/internal/employees/E-42").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.employeeId").value(42))
                .andExpect(jsonPath("$.employeeNumber").value("E-42"))
                .andExpect(jsonPath("$.outcome").value("CREATED"));

        verify(service).upsert("E-42", EmployeeSyncRequest.builder()
                .firstName("Amina").lastName("Benali").email("amina@example.com")
                .hireDate(java.time.LocalDate.of(2024, 1, 1)).departmentCode("FIN").departmentName("Finance")
                .positionTitle("Accountant").managerNumber("E-7").build());
    }

    @Test
    @WithMockUser(roles = "HR_ADMIN")
    void upsert_shouldReturn403_forAUser_evenHrAdmin() throws Exception {
        mockMvc.perform(put("/internal/employees/E-42").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden());

        verifyNoInteractions(service);
    }

    @Test
    void upsert_shouldReturn401_withoutAToken() throws Exception {
        mockMvc.perform(put("/internal/employees/E-42").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(service);
    }

    @Test
    @WithMockUser(roles = "SERVICE")
    void upsert_shouldReturn400_forANumberHrServiceWouldRefuse() throws Exception {
        mockMvc.perform(put("/internal/employees/E 42!").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/internal/employees/" + "E".repeat(21))
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(service);
    }

    @Test
    @WithMockUser(roles = "SERVICE")
    void upsert_shouldReturn400_withTheFieldsInError() throws Exception {
        mockMvc.perform(put("/internal/employees/E-42").contentType(MediaType.APPLICATION_JSON).content("""
                        { "firstName": "Amina", "lastName": "Benali", "email": "not-an-email",
                          "departmentCode": "FIN SALES", "departmentName": "Finance", "positionTitle": "" }
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field",
                        containsInAnyOrder("email", "hireDate", "departmentCode", "positionTitle")));

        verifyNoInteractions(service);
    }
}
