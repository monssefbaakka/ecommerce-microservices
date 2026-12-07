package com.monssef.hrservice.contract;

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
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "contracts")
@Getter
@Setter
@NoArgsConstructor
public class Contract {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "employee_id", nullable = false)
    private Employee employee;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ContractType type;

    @Column(nullable = false)
    private LocalDate startDate;

    // Last day of the contract, included. None for a PERMANENT contract that has not been ended
    private LocalDate endDate;

    // BigDecimal for money, never double
    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal grossMonthlySalary;

    @Column(nullable = false, precision = 3, scale = 1)
    private BigDecimal weeklyHours;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    // True if this contract shares at least one day with [start, end]; a null end runs forever
    public boolean overlaps(LocalDate start, LocalDate end) {
        boolean startsBeforeTheOtherEnds = end == null || !startDate.isAfter(end);
        boolean endsAfterTheOtherStarts = endDate == null || !endDate.isBefore(start);
        return startsBeforeTheOtherEnds && endsAfterTheOtherStarts;
    }

    // True if the contract still runs after the given day
    public boolean runsAfter(LocalDate date) {
        return endDate == null || endDate.isAfter(date);
    }

    /**
     * Ends the contract on the given day (included). It can only be shortened: running it longer is a new
     * contract, whose dates are checked against the other ones.
     */
    public void endOn(LocalDate date) {
        if (date.isBefore(startDate)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Contract %d cannot end before it starts (%s)".formatted(id, startDate));
        }
        if (endDate != null && date.isAfter(endDate)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Contract %d already ends on %s: it can only be shortened".formatted(id, endDate));
        }
        endDate = date;
    }
}
