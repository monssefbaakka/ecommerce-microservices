package com.monssef.hrservice.payroll;

import com.monssef.hrservice.payroll.PayrollRates.ExpenseTier;
import com.monssef.hrservice.payroll.PayrollRates.TaxBracket;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.util.List;
import java.util.function.UnaryOperator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The calculator with the rates of application.yml. The expected amounts were worked out apart from this code, the
 * income tax slice by slice (each part of the income at the rate of its slice) rather than with the deductions of
 * the calculator: both ways must give the same tax.
 */
class PayrollCalculatorTest {

    static final PayrollRates RATES = new PayrollRates(
            dec("4.48"), dec("8.98"), dec("6000.00"), dec("6.40"), dec("1.60"),
            dec("2.26"), dec("4.11"),
            List.of(new ExpenseTier(dec("78000.00"), dec("35")), new ExpenseTier(null, dec("25"))),
            dec("35000.00"),
            List.of(bracket("0", "0"), bracket("40000", "10"), bracket("60000", "20"), bracket("80000", "30"),
                    bracket("100000", "34"), bracket("180000", "37")),
            dec("500.00"), 6);

    private final PayrollCalculator calculator = new PayrollCalculator(RATES);

    @ParameterizedTest(name = "gross {0}, {1} dependent(s): net {10}")
    @CsvSource({
            // gross,  dep, cnss E, cnss ER, amo E,   amo ER,  expenses, taxable,  family, IR,       net
            "0,        0,   0.00,   0.00,    0.00,    0.00,    0.00,     0.00,     0.00,   0.00,     0.00",
            "3000,     0,   134.40, 509.40,  67.80,   123.30,  1050.00,  1747.80,  0.00,   0.00,     2797.80",     // low: no IR
            "5999.99,  0,   268.80, 1018.80, 135.60,  246.60,  2100.00,  3495.59,  0.00,   16.23,    5579.36",     // just under the CNSS cap
            "6000,     0,   268.80, 1018.80, 135.60,  246.60,  2100.00,  3495.60,  0.00,   16.23,    5579.37",     // on the cap
            "6000.01,  0,   268.80, 1018.80, 135.60,  246.60,  2100.00,  3495.61,  0.00,   16.23,    5579.38",     // above: CNSS stays put
            "6500,     0,   268.80, 1058.80, 146.90,  267.15,  2275.00,  3809.30,  0.00,   47.60,    6036.70",     // 78 000 a year: 35 %
            "6500.01,  0,   268.80, 1058.80, 146.90,  267.15,  1625.00,  4459.31,  0.00,   112.60,   5971.71",     // above it: 25 %
            "8000,     0,   268.80, 1178.80, 180.80,  328.80,  2000.00,  5550.40,  0.00,   276.75,   7273.65",     // medium
            "10000,    0,   268.80, 1338.80, 226.00,  411.00,  2500.00,  7005.20,  0.00,   601.56,   8903.64",
            "10000,    2,   268.80, 1338.80, 226.00,  411.00,  2500.00,  7005.20,  83.33,  518.23,   8986.97",
            "10000,    8,   268.80, 1338.80, 226.00,  411.00,  2500.00,  7005.20,  250.00, 351.56,   9153.64",     // 6 dependents at most
            "4500,     3,   201.60, 764.10,  101.70,  184.95,  1575.00,  2621.70,  0.00,   0.00,     4196.70",     // nothing to take off
            "20000,    0,   268.80, 2138.80, 452.00,  822.00,  2916.67,  16362.53, 0.00,   3770.80,  15508.40",    // expenses capped
            "50000,    1,   268.80, 4538.80, 1130.00, 2055.00, 2916.67,  45684.53, 41.67,  14578.28, 34022.92"     // high: 37 %
    })
    void calculate(BigDecimal gross, int dependents, BigDecimal cnssEmployee, BigDecimal cnssEmployer,
                   BigDecimal amoEmployee, BigDecimal amoEmployer, BigDecimal expenses, BigDecimal taxable,
                   BigDecimal family, BigDecimal incomeTax, BigDecimal net) {
        PayrollResult result = calculator.calculate(gross, dependents);

        assertThat(result.grossSalary()).isEqualByComparingTo(gross);
        assertThat(result.cnssEmployee()).isEqualByComparingTo(cnssEmployee);
        assertThat(result.cnssEmployer()).isEqualByComparingTo(cnssEmployer);
        assertThat(result.amoEmployee()).isEqualByComparingTo(amoEmployee);
        assertThat(result.amoEmployer()).isEqualByComparingTo(amoEmployer);
        assertThat(result.professionalExpenses()).isEqualByComparingTo(expenses);
        assertThat(result.taxableIncome()).isEqualByComparingTo(taxable);
        assertThat(result.familyDeduction()).isEqualByComparingTo(family);
        assertThat(result.incomeTax()).isEqualByComparingTo(incomeTax);
        assertThat(result.netSalary()).isEqualByComparingTo(net);
        assertThat(result.netSalary()).isEqualByComparingTo(
                gross.subtract(cnssEmployee).subtract(amoEmployee).subtract(incomeTax));
    }

    @ParameterizedTest(name = "annual taxable {0}: IR {1}")
    @CsvSource({
            "0,         0.00",
            "40000,     0.00",      // top of the 0 % bracket
            "40000.01,  0.00",      // 0.001 rounded away: the tax never jumps at a boundary
            "50000,     1000.00",
            "60000,     2000.00",
            "70000,     4000.00",
            "80000,     6000.00",
            "90000,     9000.00",
            "100000,    12000.00",
            "150000,    29000.00",
            "180000,    39200.00",
            "180000.01, 39200.00",
            "250000,    65100.00"
    })
    void annualTax_atEachBoundaryOfTheScale(BigDecimal annualTaxable, BigDecimal tax) {
        assertThat(calculator.annualTax(annualTaxable)).isEqualByComparingTo(tax);
    }

    @Test
    void bracketDeductions_shouldBeThoseOfTheOfficialScale() {
        assertThat(calculator.bracketDeductions()).extracting(BigDecimal::toPlainString)
                .containsExactly("0.00", "4000.00", "10000.00", "18000.00", "22000.00", "27400.00");
    }

    @Test
    void calculate_shouldRoundTheGrossToTheCentime() {
        assertThat(calculator.calculate(dec("3000.005"), 0).grossSalary()).isEqualByComparingTo("3000.01");
    }

    @Test
    void calculate_shouldRefuseANegativeGrossOrDependents() {
        assertThatThrownBy(() -> calculator.calculate(dec("-1"), 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> calculator.calculate(dec("1000"), -1)).isInstanceOf(IllegalArgumentException.class);
    }

    // --- rates that cannot be right ---

    @Test
    void shouldRefuseARateOutside0To100() {
        assertRefused(rates -> with(rates, dec("100.01"), rates.taxBrackets(), rates.professionalExpenses()),
                "A rate is a percentage from 0 to 100: 100.01");
        assertRefused(rates -> with(rates, dec("-1"), rates.taxBrackets(), rates.professionalExpenses()),
                "A rate is a percentage from 0 to 100: -1");
    }

    @Test
    void shouldRefuseBracketsThatDoNotStartAt0OrGoDown() {
        assertRefused(rates -> with(rates, rates.cnssEmployeeRate(), List.of(), rates.professionalExpenses()),
                "The first income tax bracket must start from 0");
        assertRefused(rates -> with(rates, rates.cnssEmployeeRate(),
                        List.of(bracket("1000", "0"), bracket("40000", "10")), rates.professionalExpenses()),
                "The first income tax bracket must start from 0");
        assertRefused(rates -> with(rates, rates.cnssEmployeeRate(),
                        List.of(bracket("0", "0"), bracket("60000", "20"), bracket("40000", "30")),
                        rates.professionalExpenses()),
                "Income tax brackets must go up, in their start and their rate");
        assertRefused(rates -> with(rates, rates.cnssEmployeeRate(),
                        List.of(bracket("0", "10"), bracket("40000", "5")), rates.professionalExpenses()),
                "Income tax brackets must go up, in their start and their rate");
    }

    @Test
    void shouldRefuseExpenseTiersWithoutAnOpenLastOne() {
        assertRefused(rates -> with(rates, rates.cnssEmployeeRate(), rates.taxBrackets(), List.of()),
                "At least one professional expenses tier is needed");
        assertRefused(rates -> with(rates, rates.cnssEmployeeRate(), rates.taxBrackets(),
                        List.of(new ExpenseTier(dec("78000"), dec("35")))),
                "Only the last professional expenses tier has no upper bound");
        assertRefused(rates -> with(rates, rates.cnssEmployeeRate(), rates.taxBrackets(),
                        List.of(new ExpenseTier(null, dec("35")), new ExpenseTier(null, dec("25")))),
                "Only the last professional expenses tier has no upper bound");
        assertRefused(rates -> with(rates, rates.cnssEmployeeRate(), rates.taxBrackets(),
                        List.of(new ExpenseTier(dec("78000"), dec("35")), new ExpenseTier(dec("50000"), dec("30")),
                                new ExpenseTier(null, dec("25")))),
                "Professional expenses tiers must go up");
    }

    @Test
    void shouldRefuseNegativeAmounts() {
        assertRefused(rates -> new PayrollRates(rates.cnssEmployeeRate(), rates.cnssEmployerRate(), dec("-1"),
                        rates.familyAllowanceRate(), rates.trainingTaxRate(), rates.amoEmployeeRate(),
                        rates.amoEmployerRate(), rates.professionalExpenses(), rates.professionalExpensesCap(),
                        rates.taxBrackets(), rates.dependentDeduction(), rates.maxDependents()),
                "CNSS monthly cap cannot be negative: -1");
        assertRefused(rates -> new PayrollRates(rates.cnssEmployeeRate(), rates.cnssEmployerRate(),
                        rates.cnssMonthlyCap(), rates.familyAllowanceRate(), rates.trainingTaxRate(),
                        rates.amoEmployeeRate(), rates.amoEmployerRate(), rates.professionalExpenses(),
                        rates.professionalExpensesCap(), rates.taxBrackets(), rates.dependentDeduction(), -1),
                "max dependents cannot be negative: -1");
    }

    private static void assertRefused(UnaryOperator<PayrollRates> change, String message) {
        assertThatThrownBy(() -> new PayrollCalculator(change.apply(RATES)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(message);
    }

    // The rates of application.yml with another CNSS employee rate, brackets and expense tiers
    private static PayrollRates with(PayrollRates rates, BigDecimal cnssEmployeeRate, List<TaxBracket> brackets,
                                     List<ExpenseTier> tiers) {
        return new PayrollRates(cnssEmployeeRate, rates.cnssEmployerRate(), rates.cnssMonthlyCap(),
                rates.familyAllowanceRate(), rates.trainingTaxRate(), rates.amoEmployeeRate(),
                rates.amoEmployerRate(), tiers, rates.professionalExpensesCap(), brackets,
                rates.dependentDeduction(), rates.maxDependents());
    }

    private static TaxBracket bracket(String from, String rate) {
        return new TaxBracket(dec(from), dec(rate));
    }

    private static BigDecimal dec(String value) {
        return new BigDecimal(value);
    }
}
