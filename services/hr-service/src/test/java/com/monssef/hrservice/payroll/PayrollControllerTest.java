package com.monssef.hrservice.payroll;

import com.monssef.hrservice.auth.CurrentUser;
import com.monssef.hrservice.auth.JwtService;
import com.monssef.hrservice.config.SecurityConfig;
import com.monssef.hrservice.payroll.dto.PayslipDTO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Routes and roles of the payroll endpoints; who reads which payslip is PayrollService's
@WebMvcTest(PayrollController.class)
@Import(SecurityConfig.class)
class PayrollControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PayrollService service;

    @MockitoBean
    private JwtService jwtService; // required by SecurityConfig (JWT filter)

    @Test
    @WithMockUser(username = "hr@example.com", roles = "HR_ADMIN")
    void generate_shouldReturn201WithLocation_forHrAdmin() throws Exception {
        when(service.generate("hr@example.com", 4L, 2026, 12)).thenReturn(PayslipDTO.builder().id(9L).year(2026)
                .month(12).netSalary(new BigDecimal("8986.97")).build());

        mockMvc.perform(post("/api/hr/payroll/4/2026/12"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/api/hr/payroll/4/2026/12"))
                .andExpect(jsonPath("$.netSalary").value(8986.97));
    }

    @Test
    @WithMockUser(roles = "MANAGER")
    void generate_shouldReturn403_forAManager() throws Exception {
        mockMvc.perform(post("/api/hr/payroll/4/2026/12"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(service);
    }

    @Test
    @WithMockUser(roles = "HR_ADMIN")
    void generate_shouldReturn400_onAMonthThatIsNotANumber() throws Exception {
        mockMvc.perform(post("/api/hr/payroll/4/2026/dec"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(service);
    }

    @Test
    @WithMockUser(username = "amina@example.com", roles = "EMPLOYEE")
    void findOne_shouldBeOpenToAnEmployee_forTheServiceToCheck() throws Exception {
        mockMvc.perform(get("/api/hr/payroll/4/2026/12"))
                .andExpect(status().isOk());

        verify(service).findOne(new CurrentUser("amina@example.com", false), 4L, 2026, 12);
    }

    @Test
    @WithMockUser(username = "amina@example.com", roles = "EMPLOYEE")
    void exportPdf_shouldSendAnAttachment() throws Exception {
        when(service.exportPdf(new CurrentUser("amina@example.com", false), 4L, 2026, 12))
                .thenReturn(new PayrollService.PayslipFile("bulletin-E-4-2026-12.pdf", "%PDF-1.4".getBytes()));

        mockMvc.perform(get("/api/hr/payroll/4/2026/12/pdf"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"bulletin-E-4-2026-12.pdf\""))
                .andExpect(content().bytes("%PDF-1.4".getBytes()));
    }

    @Test
    @WithMockUser(roles = "USER")
    void exportPdf_shouldReturn403_forAShopAccount() throws Exception {
        mockMvc.perform(get("/api/hr/payroll/4/2026/12/pdf"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "amina@example.com", roles = "EMPLOYEE")
    void findMine_shouldListTheCallersPayslips() throws Exception {
        when(service.findMine("amina@example.com")).thenReturn(List.of(PayslipDTO.builder().month(11).build()));

        mockMvc.perform(get("/api/hr/employees/me/payslips"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].month").value(11));
    }

    @Test
    @WithMockUser(roles = "MANAGER")
    void findByEmployee_shouldBeForHrAdminOnly() throws Exception {
        mockMvc.perform(get("/api/hr/employees/4/payslips"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(service);
    }

    @Test
    @WithMockUser(roles = "HR_ADMIN")
    void findByEmployee_shouldListForHrAdmin() throws Exception {
        mockMvc.perform(get("/api/hr/employees/4/payslips"))
                .andExpect(status().isOk());

        verify(service).findByEmployee(4L);
    }
}
