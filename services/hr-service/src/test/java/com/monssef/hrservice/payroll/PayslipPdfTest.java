package com.monssef.hrservice.payroll;

import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import com.monssef.hrservice.contract.Contract;
import com.monssef.hrservice.contract.ContractType;
import com.monssef.hrservice.employee.Employee;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;

import static com.monssef.hrservice.employee.EmployeeFixtures.employee;
import static org.assertj.core.api.Assertions.assertThat;

// The PDF of a payslip, read back as text
class PayslipPdfTest {

    private final PayslipPdf pdf = new PayslipPdf();

    @Test
    void render_shouldShowTheEmployeeThePeriodAndEveryAmount() throws Exception {
        byte[] bytes = pdf.render(payslip());

        assertThat(new String(bytes, 0, 5)).isEqualTo("%PDF-");
        String text = new PdfTextExtractor(new PdfReader(bytes)).getTextFromPage(1);
        assertThat(text)
                .contains("Bulletin de paie")
                .contains("Décembre 2026")
                .contains("First4 Last4")
                .contains("E-4")
                .contains("Accountant")
                .contains("Finance")
                .contains("01/01/2024")
                .contains("PERMANENT")
                .contains("10 000,00 MAD")    // gross
                .contains("268,80 MAD")       // CNSS
                .contains("226,00 MAD")       // AMO
                .contains("518,23 MAD")       // IR, 2 dependents
                .contains("8 986,97 MAD")     // net
                .contains("11 749,80 MAD")    // employer cost
                .contains("à vérifier avec la réglementation marocaine en vigueur");
    }

    @Test
    void fileName_shouldNameTheEmployeeAndTheMonth() {
        assertThat(PayslipPdf.fileName(payslip())).isEqualTo("bulletin-E-4-2026-12.pdf");
    }

    @Test
    void money_shouldGroupTheThousandsWithAPlainSpace() {
        assertThat(PayslipPdf.money(new BigDecimal("1234567.5"))).isEqualTo("1 234 567,50 MAD");
        assertThat(PayslipPdf.money(new BigDecimal("0"))).isEqualTo("0,00 MAD");
    }

    private Payslip payslip() {
        Employee amina = employee(4L, "amina@example.com", null);
        amina.setDependents(2);
        Contract contract = new Contract();
        contract.setId(7L);
        contract.setType(ContractType.PERMANENT);
        contract.setStartDate(LocalDate.of(2024, 1, 1));
        contract.setGrossMonthlySalary(new BigDecimal("10000.00"));
        PayrollResult amounts = new PayrollCalculator(PayrollCalculatorTest.RATES)
                .calculate(contract.getGrossMonthlySalary(), 2);
        Payslip payslip = Payslip.of(amina, contract, YearMonth.of(2026, 12), amounts, "hr@example.com");
        payslip.setCreatedAt(Instant.parse("2026-12-31T10:00:00Z"));
        return payslip;
    }
}
