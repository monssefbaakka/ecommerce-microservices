package com.monssef.hrservice.department;

import com.monssef.hrservice.auth.JwtService;
import com.monssef.hrservice.common.ResourceNotFoundException;
import com.monssef.hrservice.config.SecurityConfig;
import com.monssef.hrservice.department.dto.DepartmentDTO;
import com.monssef.hrservice.department.dto.DepartmentRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(DepartmentController.class)
@Import(SecurityConfig.class)
class DepartmentControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private DepartmentService service;

    @MockitoBean
    private JwtService jwtService; // required by SecurityConfig (JWT filter)

    @Test
    @WithMockUser(roles = "EMPLOYEE")
    void findAll_shouldReturnTheDepartments() throws Exception {
        when(service.findAll()).thenReturn(List.of(new DepartmentDTO(1L, "FIN", "Finance", null, null)));

        mockMvc.perform(get("/api/hr/departments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("FIN"))
                .andExpect(jsonPath("$[0].name").value("Finance"));
    }

    @Test
    @WithMockUser(roles = "EMPLOYEE")
    void findById_shouldReturn404_whenUnknown() throws Exception {
        when(service.findById(99L)).thenThrow(new ResourceNotFoundException("Department", 99L));

        mockMvc.perform(get("/api/hr/departments/99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Department with id 99 not found"));
    }

    @Test
    @WithMockUser(roles = "HR_ADMIN")
    void create_shouldReturn201WithLocation() throws Exception {
        when(service.create(any(DepartmentRequest.class)))
                .thenReturn(new DepartmentDTO(1L, "FIN", "Finance", null, null));

        mockMvc.perform(post("/api/hr/departments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new DepartmentRequest("fin", "Finance", null))))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/api/hr/departments/1"))
                .andExpect(jsonPath("$.code").value("FIN"));
    }

    @Test
    @WithMockUser(roles = "HR_ADMIN")
    void create_shouldReturn400_whenCodeHasSpaces() throws Exception {
        mockMvc.perform(post("/api/hr/departments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new DepartmentRequest("F I N", "Finance", null))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("code"));

        verifyNoInteractions(service);
    }

    @Test
    @WithMockUser(roles = "HR_ADMIN")
    void create_shouldReturn400_whenNameIsBlank() throws Exception {
        mockMvc.perform(post("/api/hr/departments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new DepartmentRequest("FIN", " ", null))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("name"));
    }

    @Test
    @WithMockUser(roles = "HR_ADMIN")
    void update_shouldReturnTheDepartment() throws Exception {
        when(service.update(eq(1L), any(DepartmentRequest.class)))
                .thenReturn(new DepartmentDTO(1L, "ACC", "Accounting", null, null));

        mockMvc.perform(put("/api/hr/departments/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new DepartmentRequest("ACC", "Accounting", null))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Accounting"));
    }

    @Test
    @WithMockUser(roles = "HR_ADMIN")
    void delete_shouldReturn204() throws Exception {
        mockMvc.perform(delete("/api/hr/departments/1"))
                .andExpect(status().isNoContent());

        verify(service).delete(1L);
    }

    @Test
    @WithMockUser(roles = "MANAGER")
    void create_shouldReturn403_forAManager() throws Exception {
        mockMvc.perform(post("/api/hr/departments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new DepartmentRequest("FIN", "Finance", null))))
                .andExpect(status().isForbidden());

        verifyNoInteractions(service);
    }
}
