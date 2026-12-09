package com.monssef.hrservice.onboarding;

import com.monssef.hrservice.auth.CurrentUser;
import com.monssef.hrservice.auth.JwtService;
import com.monssef.hrservice.config.SecurityConfig;
import com.monssef.hrservice.onboarding.dto.OnboardingTaskDTO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Routes and roles of the onboarding tasks; whose tasks the caller reads or ticks is OnboardingTaskService's
@WebMvcTest(OnboardingTaskController.class)
@Import(SecurityConfig.class)
class OnboardingTaskControllerTest {

    private static final CurrentUser MANAGER = new CurrentUser("manager@example.com", false);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private OnboardingTaskService service;

    @MockitoBean
    private JwtService jwtService; // required by SecurityConfig (JWT filter)

    @Test
    @WithMockUser(username = "amina@example.com", roles = "EMPLOYEE")
    void findMine_shouldListTheCallersTasks() throws Exception {
        when(service.findMine("amina@example.com", null)).thenReturn(List.of(OnboardingTaskDTO.builder()
                .id(11L).type(TaskType.ONBOARDING).label("Préparer le poste").build()));

        mockMvc.perform(get("/api/hr/employees/me/tasks"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].label").value("Préparer le poste"))
                .andExpect(jsonPath("$[0].type").value("ONBOARDING"));
    }

    @Test
    @WithMockUser(username = "manager@example.com", roles = "MANAGER")
    void findByEmployee_shouldPassTheType() throws Exception {
        mockMvc.perform(get("/api/hr/employees/2/tasks").param("type", "OFFBOARDING"))
                .andExpect(status().isOk());

        verify(service).findByEmployee(MANAGER, 2L, TaskType.OFFBOARDING);
    }

    @Test
    @WithMockUser(roles = "HR_ADMIN")
    void findByEmployee_shouldReturn400_onAnUnknownType() throws Exception {
        mockMvc.perform(get("/api/hr/employees/2/tasks").param("type", "TRAINING"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(service);
    }

    @Test
    @WithMockUser(roles = "EMPLOYEE")
    void findByEmployee_shouldReturn403_forAnEmployee() throws Exception {
        mockMvc.perform(get("/api/hr/employees/2/tasks"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(service);
    }

    @Test
    @WithMockUser(username = "manager@example.com", roles = "MANAGER")
    void setDone_shouldTickTheTask() throws Exception {
        when(service.setDone(MANAGER, 2L, 11L, true)).thenReturn(OnboardingTaskDTO.builder()
                .id(11L).done(true).doneBy("manager@example.com").build());

        mockMvc.perform(patch("/api/hr/employees/2/tasks/11")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"done\": true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.done").value(true))
                .andExpect(jsonPath("$.doneBy").value("manager@example.com"));
    }

    @Test
    @WithMockUser(roles = "HR_ADMIN")
    void setDone_shouldReturn400_withoutDone() throws Exception {
        mockMvc.perform(patch("/api/hr/employees/2/tasks/11")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(service);
    }

    @Test
    @WithMockUser(roles = "EMPLOYEE")
    void setDone_shouldReturn403_forAnEmployee() throws Exception {
        mockMvc.perform(patch("/api/hr/employees/2/tasks/11")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"done\": true}"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(service);
    }
}
