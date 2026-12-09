package com.monssef.hrservice.payroll;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

// hr.payroll read into the PayrollCalculator, the way application.yml writes it
class PayrollConfigTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(PayrollConfig.class);

    private static final String[] RATES = {
            "hr.payroll.cnss.employee-rate=4.48",
            "hr.payroll.cnss.employer-rate=8.98",
            "hr.payroll.cnss.monthly-cap=6000",
            "hr.payroll.cnss.family-allowance-rate=6.40",
            "hr.payroll.cnss.training-tax-rate=1.60",
            "hr.payroll.amo.employee-rate=2.26",
            "hr.payroll.amo.employer-rate=4.11",
            "hr.payroll.professional-expenses.tiers[0].up-to=78000",
            "hr.payroll.professional-expenses.tiers[0].rate=35",
            "hr.payroll.professional-expenses.tiers[1].rate=25",
            "hr.payroll.professional-expenses.annual-cap=35000",
            "hr.payroll.income-tax.brackets[0].from=0",
            "hr.payroll.income-tax.brackets[0].rate=0",
            "hr.payroll.income-tax.brackets[1].from=40000",
            "hr.payroll.income-tax.brackets[1].rate=10",
            "hr.payroll.income-tax.brackets[2].from=60000",
            "hr.payroll.income-tax.brackets[2].rate=20",
            "hr.payroll.income-tax.brackets[3].from=80000",
            "hr.payroll.income-tax.brackets[3].rate=30",
            "hr.payroll.income-tax.brackets[4].from=100000",
            "hr.payroll.income-tax.brackets[4].rate=34",
            "hr.payroll.income-tax.brackets[5].from=180000",
            "hr.payroll.income-tax.brackets[5].rate=37",
            "hr.payroll.income-tax.dependent-deduction=500",
            "hr.payroll.income-tax.max-dependents=6"
    };

    @Test
    void shouldReadEveryRate() {
        runner.withPropertyValues(RATES).run(context -> {
            PayrollResult result = context.getBean(PayrollCalculator.class).calculate(new BigDecimal("10000"), 2);
            assertThat(result.netSalary()).isEqualByComparingTo("8986.97");
            assertThat(result.cnssEmployer()).isEqualByComparingTo("1338.80");
        });
    }

    @Test
    void shouldStopTheStartup_withoutTheRates() {
        runner.run(context -> assertThat(context).hasFailed()
                .getFailure().hasStackTraceContaining("Missing hr.payroll.cnss"));
    }

    @Test
    void shouldStopTheStartup_onAMissingRate() {
        runner.withPropertyValues(RATES).withPropertyValues("hr.payroll.amo.employer-rate=")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().hasStackTraceContaining("Missing hr.payroll.amo.employer-rate"));
    }

    @Test
    void shouldStopTheStartup_onBracketsThatGoDown() {
        runner.withPropertyValues(RATES).withPropertyValues("hr.payroll.income-tax.brackets[5].from=90000")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().hasStackTraceContaining("Income tax brackets must go up"));
    }
}
