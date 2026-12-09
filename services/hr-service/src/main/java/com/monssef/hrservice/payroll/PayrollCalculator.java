package com.monssef.hrservice.payroll;

import com.monssef.hrservice.payroll.PayrollRates.ExpenseTier;
import com.monssef.hrservice.payroll.PayrollRates.TaxBracket;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * The payslip of one month, from the gross salary and the number of dependents. Pure Java: no Spring, no clock,
 * no database, the same inputs always give the same amounts. Every amount is rounded to the centime, half up.
 *
 * <p>The income tax is yearly: the month's taxable income times 12 goes through the brackets, the tax found is
 * divided by 12. In its bracket, the tax is the whole income times the bracket's rate, less the bracket's
 * deduction (the "somme à déduire" of the official scale); the deductions are worked out from the brackets, so the
 * configuration only holds thresholds and rates, and can never list a deduction that does not match them.
 */
public class PayrollCalculator {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal MONTHS = BigDecimal.valueOf(12);

    private final PayrollRates rates;
    private final List<BigDecimal> bracketDeductions;

    public PayrollCalculator(PayrollRates rates) {
        validate(rates);
        this.rates = rates;
        this.bracketDeductions = deductions(rates.taxBrackets());
    }

    public PayrollResult calculate(BigDecimal grossSalary, int dependents) {
        if (grossSalary.signum() < 0) {
            throw new IllegalArgumentException("gross salary cannot be negative: " + grossSalary);
        }
        if (dependents < 0) {
            throw new IllegalArgumentException("dependents cannot be negative: " + dependents);
        }
        BigDecimal gross = money(grossSalary);
        BigDecimal cnssBase = gross.min(rates.cnssMonthlyCap());
        BigDecimal cnssEmployee = percent(cnssBase, rates.cnssEmployeeRate());
        BigDecimal cnssEmployer = percent(cnssBase, rates.cnssEmployerRate())
                .add(percent(gross, rates.familyAllowanceRate()))
                .add(percent(gross, rates.trainingTaxRate()));
        BigDecimal amoEmployee = percent(gross, rates.amoEmployeeRate());
        BigDecimal amoEmployer = percent(gross, rates.amoEmployerRate());
        BigDecimal expenses = professionalExpenses(gross);
        BigDecimal taxable = gross.subtract(expenses).subtract(cnssEmployee).subtract(amoEmployee).max(BigDecimal.ZERO);

        BigDecimal taxBeforeFamily = annualTax(taxable.multiply(MONTHS));
        BigDecimal family = familyDeduction(dependents).min(taxBeforeFamily);
        BigDecimal incomeTax = monthly(taxBeforeFamily.subtract(family));
        BigDecimal net = gross.subtract(cnssEmployee).subtract(amoEmployee).subtract(incomeTax);
        return new PayrollResult(gross, cnssEmployee, cnssEmployer, amoEmployee, amoEmployer, expenses, taxable,
                monthly(family), incomeTax, net);
    }

    /**
     * The yearly income tax of an annual taxable income, before the family deduction: the income times the rate of
     * its bracket, less the bracket's deduction. Never negative.
     */
    public BigDecimal annualTax(BigDecimal annualTaxableIncome) {
        List<TaxBracket> brackets = rates.taxBrackets();
        int index = 0;
        for (int i = 1; i < brackets.size(); i++) {
            if (annualTaxableIncome.compareTo(brackets.get(i).from()) > 0) {
                index = i;
            }
        }
        BigDecimal tax = annualTaxableIncome.multiply(brackets.get(index).rate()).divide(HUNDRED)
                .subtract(bracketDeductions.get(index));
        return money(tax.max(BigDecimal.ZERO));
    }

    // The deduction of each bracket, from the lowest: what keeps the tax continuous from one bracket to the next
    public List<BigDecimal> bracketDeductions() {
        return bracketDeductions;
    }

    // The share of the gross of the tier its annual amount falls in, up to the yearly ceiling spread over 12 months
    private BigDecimal professionalExpenses(BigDecimal gross) {
        BigDecimal annualGross = gross.multiply(MONTHS);
        BigDecimal rate = rates.professionalExpenses().stream()
                .filter(tier -> tier.upTo() == null || annualGross.compareTo(tier.upTo()) <= 0)
                .findFirst()
                .orElseThrow() // the last tier has no upper bound (validate)
                .rate();
        return percent(gross, rate).min(monthly(rates.professionalExpensesCap()));
    }

    private BigDecimal familyDeduction(int dependents) {
        return rates.dependentDeduction().multiply(BigDecimal.valueOf(Math.min(dependents, rates.maxDependents())));
    }

    private static List<BigDecimal> deductions(List<TaxBracket> brackets) {
        List<BigDecimal> deductions = new ArrayList<>();
        BigDecimal deduction = money(BigDecimal.ZERO);
        deductions.add(deduction);
        for (int i = 1; i < brackets.size(); i++) {
            BigDecimal step = brackets.get(i).rate().subtract(brackets.get(i - 1).rate());
            deduction = deduction.add(brackets.get(i).from().multiply(step).divide(HUNDRED));
            deductions.add(money(deduction));
        }
        return List.copyOf(deductions);
    }

    private static BigDecimal percent(BigDecimal amount, BigDecimal rate) {
        return money(amount.multiply(rate).divide(HUNDRED));
    }

    private static BigDecimal monthly(BigDecimal annual) {
        return annual.divide(MONTHS, 2, RoundingMode.HALF_UP);
    }

    private static BigDecimal money(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP);
    }

    private static void validate(PayrollRates rates) {
        List.of(rates.cnssEmployeeRate(), rates.cnssEmployerRate(), rates.familyAllowanceRate(),
                rates.trainingTaxRate(), rates.amoEmployeeRate(), rates.amoEmployerRate()).forEach(PayrollCalculator::checkRate);
        checkNotNegative("CNSS monthly cap", rates.cnssMonthlyCap());
        checkNotNegative("professional expenses cap", rates.professionalExpensesCap());
        checkNotNegative("dependent deduction", rates.dependentDeduction());
        if (rates.maxDependents() < 0) {
            throw new IllegalArgumentException("max dependents cannot be negative: " + rates.maxDependents());
        }

        List<ExpenseTier> tiers = rates.professionalExpenses();
        if (tiers.isEmpty()) {
            throw new IllegalArgumentException("At least one professional expenses tier is needed");
        }
        for (int i = 0; i < tiers.size(); i++) {
            ExpenseTier tier = tiers.get(i);
            checkRate(tier.rate());
            boolean last = i == tiers.size() - 1;
            if (last != (tier.upTo() == null)) {
                throw new IllegalArgumentException("Only the last professional expenses tier has no upper bound");
            }
            if (!last && i > 0 && tier.upTo().compareTo(tiers.get(i - 1).upTo()) <= 0) {
                throw new IllegalArgumentException("Professional expenses tiers must go up");
            }
        }

        List<TaxBracket> brackets = rates.taxBrackets();
        if (brackets.isEmpty() || brackets.getFirst().from().signum() != 0) {
            throw new IllegalArgumentException("The first income tax bracket must start from 0");
        }
        for (int i = 0; i < brackets.size(); i++) {
            checkRate(brackets.get(i).rate());
            if (i > 0 && (brackets.get(i).from().compareTo(brackets.get(i - 1).from()) <= 0
                    || brackets.get(i).rate().compareTo(brackets.get(i - 1).rate()) < 0)) {
                throw new IllegalArgumentException("Income tax brackets must go up, in their start and their rate");
            }
        }
    }

    private static void checkRate(BigDecimal rate) {
        if (rate.signum() < 0 || rate.compareTo(HUNDRED) > 0) {
            throw new IllegalArgumentException("A rate is a percentage from 0 to 100: " + rate);
        }
    }

    private static void checkNotNegative(String name, BigDecimal amount) {
        if (amount.signum() < 0) {
            throw new IllegalArgumentException(name + " cannot be negative: " + amount);
        }
    }
}
