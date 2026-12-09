package com.monssef.hrservice.payroll;

import java.math.BigDecimal;

/**
 * The amounts of one month's payslip, in dirhams, rounded to the centime.
 *
 * @param grossSalary          the gross monthly salary
 * @param cnssEmployee         CNSS taken from the salary
 * @param cnssEmployer         CNSS paid by the employer on top: capped share, family allowances, training tax
 * @param amoEmployee          AMO taken from the salary
 * @param amoEmployer          AMO paid by the employer on top
 * @param professionalExpenses the flat deduction before the income tax
 * @param taxableIncome        gross - professional expenses - CNSS - AMO (employee shares)
 * @param familyDeduction      income tax taken off for the dependents this month
 * @param incomeTax            income tax (IR) withheld this month
 * @param netSalary            what the employee is paid: gross - CNSS - AMO - IR
 */
public record PayrollResult(
        BigDecimal grossSalary,
        BigDecimal cnssEmployee,
        BigDecimal cnssEmployer,
        BigDecimal amoEmployee,
        BigDecimal amoEmployer,
        BigDecimal professionalExpenses,
        BigDecimal taxableIncome,
        BigDecimal familyDeduction,
        BigDecimal incomeTax,
        BigDecimal netSalary) {
}
