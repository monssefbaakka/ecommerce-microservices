package com.monssef.hrservice.leave;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;

@Entity
@Table(name = "leave_types")
@Getter
@Setter
@NoArgsConstructor
public class LeaveType {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // Short name, e.g. "ANNUAL": unique, always in upper case (LeaveTypeService)
    @Column(nullable = false, unique = true, length = 20)
    private String code;

    // Unique whatever its case (index on upper(name), V6)
    @Column(nullable = false, length = 100)
    private String name;

    // Working days an employee gets each year; null when the type is not counted against a balance
    private Integer annualDays;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    public boolean hasBalance() {
        return annualDays != null;
    }
}
