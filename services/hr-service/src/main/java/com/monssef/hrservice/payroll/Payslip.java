package com.monssef.hrservice.payroll;

import com.monssef.hrservice.contract.Contract;
import com.monssef.hrservice.employee.Employee;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.YearMonth;

// The payslip of one employee for one month, as calculated when it was generated (V11)
@Entity
@Table(name = "payslips")
@Getter
@Setter
@NoArgsConstructor
public class Payslip {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "employee_id", nullable = false)
    private Employee employee;

    // The contract whose salary it was calculated from
    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "contract_id", nullable = false)
    private Contract contract;

    @Column(nullable = false)
    private int year;

    @Column(nullable = false)
    private int month;

    // The employee's dependents at that moment
    @Column(nullable = false)
    private int dependents;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal grossSalary;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal cnssEmployee;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal cnssEmployer;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal amoEmployee;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal amoEmployer;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal professionalExpenses;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal taxableIncome;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal familyDeduction;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal incomeTax;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal netSalary;

    // Email of the HR_ADMIN account that generated it
    @Column(nullable = false)
    private String generatedBy;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    public static Payslip of(Employee employee, Contract contract, YearMonth period, PayrollResult amounts,
                             String generatedBy) {
        Payslip payslip = new Payslip();
        payslip.employee = employee;
        payslip.contract = contract;
        payslip.year = period.getYear();
        payslip.month = period.getMonthValue();
        payslip.dependents = employee.getDependents();
        payslip.grossSalary = amounts.grossSalary();
        payslip.cnssEmployee = amounts.cnssEmployee();
        payslip.cnssEmployer = amounts.cnssEmployer();
        payslip.amoEmployee = amounts.amoEmployee();
        payslip.amoEmployer = amounts.amoEmployer();
        payslip.professionalExpenses = amounts.professionalExpenses();
        payslip.taxableIncome = amounts.taxableIncome();
        payslip.familyDeduction = amounts.familyDeduction();
        payslip.incomeTax = amounts.incomeTax();
        payslip.netSalary = amounts.netSalary();
        payslip.generatedBy = generatedBy;
        return payslip;
    }

    public YearMonth getPeriod() {
        return YearMonth.of(year, month);
    }

    // What the month costs the employer: the gross and the employer's contributions on top of it
    public BigDecimal getEmployerCost() {
        return grossSalary.add(cnssEmployer).add(amoEmployer);
    }
}
