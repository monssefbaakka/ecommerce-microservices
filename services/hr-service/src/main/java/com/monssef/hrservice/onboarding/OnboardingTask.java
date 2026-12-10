package com.monssef.hrservice.onboarding;

import com.monssef.hrservice.employee.Employee;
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
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.time.LocalDate;

// A task of an employee's onboarding or offboarding checklist (V12): only its state changes once made
@Entity
@Table(name = "onboarding_tasks")
@Getter
@NoArgsConstructor
public class OnboardingTask {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "employee_id", nullable = false)
    private Employee employee;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TaskType type;

    // Its place in the checklist, as in the configuration
    @Column(nullable = false)
    private int sortOrder;

    @Column(nullable = false, length = 200)
    private String label;

    @Column(nullable = false)
    private LocalDate dueDate;

    @Column(nullable = false)
    private boolean done;

    // Both set exactly while it is done (CHECK of V12)
    private Instant doneAt;

    private String doneBy;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private Instant updatedAt;

    public static OnboardingTask of(Employee employee, TaskType type, int sortOrder, String label, LocalDate dueDate) {
        OnboardingTask task = new OnboardingTask();
        task.employee = employee;
        task.type = type;
        task.sortOrder = sortOrder;
        task.label = label;
        task.dueDate = dueDate;
        return task;
    }

    // Ticking a task already done keeps who did it first
    public void markDone(String by, Instant at) {
        if (!done) {
            done = true;
            doneBy = by;
            doneAt = at;
        }
    }

    public void markNotDone() {
        done = false;
        doneBy = null;
        doneAt = null;
    }
}
