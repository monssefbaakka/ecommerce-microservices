package com.monssef.hrservice.leave;

import com.monssef.hrservice.auth.JwtService;
import com.monssef.hrservice.config.SecurityConfig;
import com.monssef.hrservice.leave.dto.LeaveTypeDTO;
import com.monssef.hrservice.leave.dto.LeaveTypeRequest;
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
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(LeaveTypeController.class)
@Import(SecurityConfig.class)
class LeaveTypeControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private LeaveTypeService service;

    @MockitoBean
    private JwtService jwtService; // required by SecurityConfig (JWT filter)

    @Test
    @WithMockUser(roles = "EMPLOYEE")
    void findAll_shouldBeOpenToAnyEmployee() throws Exception {
        when(service.findAll()).thenReturn(List.of(new LeaveTypeDTO(1L, "ANNUAL", "Congé annuel", 18, null)));

        mockMvc.perform(get("/api/hr/leave-types"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("ANNUAL"))
                .andExpect(jsonPath("$[0].annualDays").value(18));
    }

    @Test
    @WithMockUser(roles = "USER")
    void findAll_shouldReturn403_forAShopAccount() throws Exception {
        mockMvc.perform(get("/api/hr/leave-types"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "HR_ADMIN")
    void create_shouldReturn201WithLocation() throws Exception {
        when(service.create(any(LeaveTypeRequest.class)))
                .thenReturn(new LeaveTypeDTO(5L, "PATERNITY", "Congé de paternité", 15, null));

        mockMvc.perform(post("/api/hr/leave-types")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new LeaveTypeRequest("paternity", "Congé de paternité", 15))))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/api/hr/leave-types/5"));
    }

    @Test
    @WithMockUser(roles = "HR_ADMIN")
    void create_shouldReturn400_whenAnnualDaysIsZero() throws Exception {
        mockMvc.perform(post("/api/hr/leave-types")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LeaveTypeRequest("X", "X", 0))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("annualDays"));

        verifyNoInteractions(service);
    }

    @Test
    @WithMockUser(roles = "MANAGER")
    void update_shouldReturn403_forAManager() throws Exception {
        mockMvc.perform(put("/api/hr/leave-types/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LeaveTypeRequest("ANNUAL", "Congé annuel", 30))))
                .andExpect(status().isForbidden());

        verifyNoInteractions(service);
    }
}
