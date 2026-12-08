package com.monssef.hrservice.leave;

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
import org.hibernate.annotations.UpdateTimestamp;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;

// The days of one type an employee has for one calendar year, and those approved requests took
@Entity
@Table(name = "leave_balances")
@Getter
@Setter
@NoArgsConstructor
public class LeaveBalance {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "employee_id", nullable = false)
    private Employee employee;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "leave_type_id", nullable = false)
    private LeaveType leaveType;

    @Column(nullable = false)
    private int year;

    @Column(nullable = false)
    private int totalDays;

    @Column(nullable = false)
    private int usedDays;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private Instant updatedAt;

    // Opened with the full allowance of the type
    public static LeaveBalance open(Employee employee, LeaveType leaveType, int year) {
        LeaveBalance balance = new LeaveBalance();
        balance.setEmployee(employee);
        balance.setLeaveType(leaveType);
        balance.setYear(year);
        balance.setTotalDays(leaveType.getAnnualDays());
        return balance;
    }

    public int getRemainingDays() {
        return totalDays - usedDays;
    }

    // An approved request takes its days of this year
    public void take(int days) {
        if (days > getRemainingDays()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, insufficient(year, getRemainingDays(), days));
        }
        usedDays += days;
    }

    // A cancelled request gives back what it took
    public void giveBack(int days) {
        usedDays = Math.max(0, usedDays - days);
    }

    static String insufficient(int year, int available, int requested) {
        return "Insufficient leave balance for %d: %d day(s) available, %d requested".formatted(year, available, requested);
    }
}
