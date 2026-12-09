package com.monssef.hrservice.attendance;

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
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDate;

// A day an employee checked in: PRESENT or LATE, never ABSENT nor ON_LEAVE (V9)
@Entity
@Table(name = "attendances")
@Getter
@Setter
@NoArgsConstructor
public class Attendance {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "employee_id", nullable = false)
    private Employee employee;

    // The day of the check-in, in Casablanca
    @Column(nullable = false)
    private LocalDate workDate;

    @Column(nullable = false)
    private Instant checkIn;

    private Instant checkOut;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AttendanceStatus status;

    @Column(nullable = false)
    private int lateMinutes;

    // Both set by the check-out
    private Integer workedMinutes;

    private Integer overtimeMinutes;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private Instant updatedAt;

    public static Attendance checkIn(Employee employee, LocalDate day, Instant at, int lateMinutes,
                                     AttendanceStatus status) {
        Attendance attendance = new Attendance();
        attendance.employee = employee;
        attendance.workDate = day;
        attendance.checkIn = at;
        attendance.lateMinutes = lateMinutes;
        attendance.status = status;
        return attendance;
    }

    public boolean isCheckedOut() {
        return checkOut != null;
    }

    public void checkOut(Instant at, int worked, int overtime) {
        if (isCheckedOut()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "You already checked out on %s".formatted(workDate));
        }
        checkOut = at;
        workedMinutes = worked;
        overtimeMinutes = overtime;
    }
}
