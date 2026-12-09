package com.monssef.hrservice.payroll;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

/**
 * The payroll rates of hr.payroll in application.yml. No default: a missing value, or brackets that do not go up,
 * stop the startup rather than produce payslips with a rate nobody chose.
 */
@Configuration
@EnableConfigurationProperties(PayrollConfig.PayrollProperties.class)
public class PayrollConfig {

    @Bean
    public PayrollCalculator payrollCalculator(PayrollProperties properties) {
        return new PayrollCalculator(properties.toRates());
    }

    @ConfigurationProperties("hr.payroll")
    public record PayrollProperties(Cnss cnss, Amo amo, ProfessionalExpenses professionalExpenses,
                                    IncomeTax incomeTax) {

        PayrollRates toRates() {
            Cnss cnss = required(this.cnss, "cnss");
            Amo amo = required(this.amo, "amo");
            ProfessionalExpenses expenses = required(professionalExpenses, "professional-expenses");
            IncomeTax tax = required(incomeTax, "income-tax");
            return new PayrollRates(
                    required(cnss.employeeRate(), "cnss.employee-rate"),
                    required(cnss.employerRate(), "cnss.employer-rate"),
                    required(cnss.monthlyCap(), "cnss.monthly-cap"),
                    required(cnss.familyAllowanceRate(), "cnss.family-allowance-rate"),
                    required(cnss.trainingTaxRate(), "cnss.training-tax-rate"),
                    required(amo.employeeRate(), "amo.employee-rate"),
                    required(amo.employerRate(), "amo.employer-rate"),
                    required(expenses.tiers(), "professional-expenses.tiers").stream()
                            .map(tier -> new PayrollRates.ExpenseTier(tier.upTo(),
                                    required(tier.rate(), "professional-expenses.tiers[].rate")))
                            .toList(),
                    required(expenses.annualCap(), "professional-expenses.annual-cap"),
                    required(tax.brackets(), "income-tax.brackets").stream()
                            .map(bracket -> new PayrollRates.TaxBracket(
                                    required(bracket.from(), "income-tax.brackets[].from"),
                                    required(bracket.rate(), "income-tax.brackets[].rate")))
                            .toList(),
                    required(tax.dependentDeduction(), "income-tax.dependent-deduction"),
                    required(tax.maxDependents(), "income-tax.max-dependents"));
        }

        private static <T> T required(T value, String name) {
            return Objects.requireNonNull(value, () -> "Missing hr.payroll." + name);
        }
    }

    public record Cnss(BigDecimal employeeRate, BigDecimal employerRate, BigDecimal monthlyCap,
                       BigDecimal familyAllowanceRate, BigDecimal trainingTaxRate) {
    }

    public record Amo(BigDecimal employeeRate, BigDecimal employerRate) {
    }

    public record ProfessionalExpenses(List<Tier> tiers, BigDecimal annualCap) {
    }

    public record Tier(BigDecimal upTo, BigDecimal rate) {
    }

    public record IncomeTax(List<Bracket> brackets, BigDecimal dependentDeduction, Integer maxDependents) {
    }

    public record Bracket(BigDecimal from, BigDecimal rate) {
    }
}
