package com.monssef.hrservice.payroll;

import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import com.monssef.hrservice.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Payslips on a real PostgreSQL, with the rates of application.yml. The clock is stopped on 15 February 2030:
 * January and February can be generated, March cannot yet.
 */
class PayrollIT extends IntegrationTest {

    private long amina;
    private long newcomer;

    @BeforeEach
    void setUpTeam() throws Exception {
        clock.setTo("2030-02-15T10:00:00");
        long position = createPosition(createDepartment("FIN", "Finance"), "Accountant");
        long manager = createEmployee("E-1", "manager@example.com", position, null);
        amina = createEmployee("E-2", "amina@example.com", position, manager);
        newcomer = createEmployee("E-3", "newcomer@example.com", position, null);
        Map<String, Object> contract = contract("PERMANENT", "2024-01-01", null);
        contract.put("grossMonthlySalary", "10000.00");
        mockMvc.perform(auth(json(post("/api/hr/employees/{id}/contracts", amina), contract), hrAdminToken()))
                .andExpect(status().isCreated());
    }

    @Test
    void generate_shouldCalculateTheMonth_onceOnly() throws Exception {
        mockMvc.perform(auth(post("/api/hr/payroll/{id}/2030/1", amina), hrAdminToken()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.grossSalary").value(10000.00))
                .andExpect(jsonPath("$.cnssEmployee").value(268.80))
                .andExpect(jsonPath("$.amoEmployee").value(226.00))
                .andExpect(jsonPath("$.taxableIncome").value(7005.20))
                .andExpect(jsonPath("$.incomeTax").value(601.56))
                .andExpect(jsonPath("$.netSalary").value(8903.64))
                .andExpect(jsonPath("$.contractType").value("PERMANENT"))
                .andExpect(jsonPath("$.generatedBy").value("hr@example.com"));

        mockMvc.perform(auth(post("/api/hr/payroll/{id}/2030/1", amina), hrAdminToken()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("The payslip of 2030-01 is already generated for employee " + amina));
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM payslips", Integer.class)).isEqualTo(1);
    }

    @Test
    void generate_shouldWritePayrollGenerated_withoutAnyAmount() throws Exception {
        mockMvc.perform(auth(post("/api/hr/payroll/{id}/2030/2", amina), hrAdminToken()))
                .andExpect(status().isCreated());

        // Only the payroll's: creating the employees wrote theirs
        assertThat(jdbcTemplate.queryForList("SELECT type FROM outbox_events WHERE type LIKE 'payroll.%'", String.class))
                .containsExactly(PayrollEvents.GENERATED);
        JsonNode event = objectMapper.readTree(jdbcTemplate.queryForObject(
                "SELECT payload FROM outbox_events WHERE type LIKE 'payroll.%'", String.class));
        assertThat(event.get("employeeEmail").asString()).isEqualTo("amina@example.com");
        assertThat(event.get("year").asInt()).isEqualTo(2030);
        assertThat(event.get("month").asInt()).isEqualTo(2);
        assertThat(event.propertyNames()).doesNotContain("grossSalary", "netSalary", "incomeTax");
    }

    @Test
    void generate_shouldRefuseAMonthToCome_andAnEmployeeWithoutContract() throws Exception {
        mockMvc.perform(auth(post("/api/hr/payroll/{id}/2030/3", amina), hrAdminToken()))
                .andExpect(status().isBadRequest());
        mockMvc.perform(auth(post("/api/hr/payroll/{id}/2030/1", newcomer), hrAdminToken()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Employee %d has no contract in 2030-01".formatted(newcomer)));
        mockMvc.perform(auth(post("/api/hr/payroll/{id}/2030/1", amina), token("manager@example.com", "MANAGER")))
                .andExpect(status().isForbidden());
    }

    @Test
    void aPayslip_shouldOnlyBeReadByTheEmployeeAndHrAdmin() throws Exception {
        mockMvc.perform(auth(post("/api/hr/payroll/{id}/2030/1", amina), hrAdminToken()))
                .andExpect(status().isCreated());

        mockMvc.perform(auth(get("/api/hr/payroll/{id}/2030/1", amina), token("amina@example.com", "EMPLOYEE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.netSalary").value(8903.64));
        mockMvc.perform(auth(get("/api/hr/employees/me/payslips"), token("amina@example.com", "EMPLOYEE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].month").value(1));
        // Not even their manager, nor through the PDF
        mockMvc.perform(auth(get("/api/hr/payroll/{id}/2030/1", amina), token("manager@example.com", "MANAGER")))
                .andExpect(status().isNotFound());
        mockMvc.perform(auth(get("/api/hr/payroll/{id}/2030/1/pdf", amina), token("newcomer@example.com", "EMPLOYEE")))
                .andExpect(status().isNotFound());
        mockMvc.perform(auth(get("/api/hr/payroll/{id}/2030/2", amina), hrAdminToken()))
                .andExpect(status().isNotFound());
    }

    @Test
    void exportPdf_shouldGiveThePayslipAsAPdf() throws Exception {
        mockMvc.perform(auth(post("/api/hr/payroll/{id}/2030/1", amina), hrAdminToken()))
                .andExpect(status().isCreated());

        MvcResult result = mockMvc.perform(auth(get("/api/hr/payroll/{id}/2030/1/pdf", amina),
                        token("amina@example.com", "EMPLOYEE")))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andReturn();

        assertThat(result.getResponse().getHeader("Content-Disposition"))
                .isEqualTo("attachment; filename=\"bulletin-E-2-2030-01.pdf\"");
        String text = new PdfTextExtractor(new PdfReader(result.getResponse().getContentAsByteArray()))
                .getTextFromPage(1);
        assertThat(text).contains("Janvier 2030").contains("Accountant").contains("Finance").contains("8 903,64 MAD");
    }
}
