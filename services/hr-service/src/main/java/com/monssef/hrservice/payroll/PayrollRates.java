package com.monssef.hrservice.payroll;

import java.math.BigDecimal;
import java.util.List;

/**
 * Every rate, cap and bracket of the payroll, in plain Java: PayrollConfig reads them from hr.payroll, the unit
 * tests write their own. Rates are percentages (4.48 for 4.48 %), amounts are in dirhams.
 *
 * @param cnssEmployeeRate          CNSS, employee share, on the gross up to the cap
 * @param cnssEmployerRate          CNSS, employer share, on the gross up to the cap
 * @param cnssMonthlyCap            the part of the gross the capped CNSS rates apply to
 * @param familyAllowanceRate       family allowances, employer only, on the whole gross
 * @param trainingTaxRate           vocational training tax, employer only, on the whole gross
 * @param amoEmployeeRate           compulsory health insurance, employee share, on the whole gross
 * @param amoEmployerRate           compulsory health insurance, employer share, on the whole gross
 * @param professionalExpenses      the flat deduction for professional expenses, by annual gross
 * @param professionalExpensesCap   its yearly ceiling
 * @param taxBrackets               the yearly income tax brackets, from the lowest
 * @param dependentDeduction        income tax taken off per dependent, per year
 * @param maxDependents             the most dependents that count
 */
public record PayrollRates(
        BigDecimal cnssEmployeeRate,
        BigDecimal cnssEmployerRate,
        BigDecimal cnssMonthlyCap,
        BigDecimal familyAllowanceRate,
        BigDecimal trainingTaxRate,
        BigDecimal amoEmployeeRate,
        BigDecimal amoEmployerRate,
        List<ExpenseTier> professionalExpenses,
        BigDecimal professionalExpensesCap,
        List<TaxBracket> taxBrackets,
        BigDecimal dependentDeduction,
        int maxDependents) {

    /**
     * @param upTo the highest annual gross of the tier, included; null for the last one
     * @param rate the share of the gross deducted, in percent
     */
    public record ExpenseTier(BigDecimal upTo, BigDecimal rate) {
    }

    /**
     * @param from the annual taxable income the bracket starts above
     * @param rate the rate of the whole income once in this bracket, in percent
     */
    public record TaxBracket(BigDecimal from, BigDecimal rate) {
    }
}
