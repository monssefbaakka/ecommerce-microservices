package com.monssef.hrservice.employee;

import com.monssef.hrservice.position.Position;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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

import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "employees")
@Getter
@Setter
@NoArgsConstructor
public class Employee {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // Matricule given by HR, unique
    @Column(nullable = false, unique = true, length = 20)
    private String employeeNumber;

    @Column(nullable = false, length = 100)
    private String firstName;

    @Column(nullable = false, length = 100)
    private String lastName;

    // Email of the employee's account in auth-service: hr-service finds the caller's record with it
    @Column(nullable = false)
    private String email;

    @Column(length = 30)
    private String phone;

    @Column(nullable = false)
    private LocalDate hireDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private EmployeeStatus status = EmployeeStatus.ACTIVE;

    // Set exactly when the employee has left (CHECK of V3)
    private LocalDate terminationDate;

    // Gives the department too
    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "position_id", nullable = false)
    private Position position;

    // Their direct manager, another employee; none at the top of the organization
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "manager_id")
    private Employee manager;

    // Spouse and children, each taking a share off the income tax (hr.payroll.income-tax)
    @Column(nullable = false)
    private int dependents;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private Instant updatedAt;

    public boolean isActive() {
        return status == EmployeeStatus.ACTIVE;
    }

    // Leaves the company at the end of the given day
    public void terminate(LocalDate date) {
        status = EmployeeStatus.TERMINATED;
        terminationDate = date;
    }

    public String getFullName() {
        return firstName + " " + lastName;
    }

    // True if this employee is the given one or one of their managers, up to the top of the organization
    public boolean isInChainOf(Employee employee) {
        for (Employee current = employee; current != null; current = current.getManager()) {
            if (current.getId().equals(id)) {
                return true;
            }
        }
        return false;
    }
}
