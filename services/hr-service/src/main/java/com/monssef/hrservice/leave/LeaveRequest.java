package com.monssef.hrservice.leave;

import com.monssef.hrservice.employee.Employee;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;

@Entity
@Table(name = "leave_requests")
@Getter
@Setter
@NoArgsConstructor
public class LeaveRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "employee_id", nullable = false)
    private Employee employee;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "leave_type_id", nullable = false)
    private LeaveType leaveType;

    // First and last day off, both included
    @Column(nullable = false)
    private LocalDate startDate;

    @Column(nullable = false)
    private LocalDate endDate;

    // Working days between the two, when the request was made
    @Column(nullable = false)
    private int daysCount;

    // The same days per calendar year: what the approval takes from each balance, and a cancellation gives back.
    // Kept as counted on the request, even if the holidays in the configuration change afterwards
    @ElementCollection
    @BatchSize(size = 50) // the days of a whole page of requests in one query
    @CollectionTable(name = "leave_request_days", joinColumns = @JoinColumn(name = "leave_request_id"))
    @MapKeyColumn(name = "year")
    @Column(name = "days", nullable = false)
    private Map<Integer, Integer> daysByYear = new TreeMap<>();

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private LeaveRequestStatus status = LeaveRequestStatus.PENDING;

    @Column(length = 500)
    private String reason;

    // Email of the account that approved or rejected it
    private String reviewedBy;

    private Instant reviewedAt;

    @Column(length = 500)
    private String reviewComment;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private Instant updatedAt;

    public void setDays(SortedMap<Integer, Integer> days) {
        daysByYear = new TreeMap<>(days);
        daysCount = days.values().stream().mapToInt(Integer::intValue).sum();
    }

    // True if this request shares at least one day with [start, end]
    public boolean overlaps(LocalDate start, LocalDate end) {
        return !startDate.isAfter(end) && !endDate.isBefore(start);
    }

    public boolean isPending() {
        return status == LeaveRequestStatus.PENDING;
    }

    public void approve(String reviewer, String comment, Instant at) {
        review(LeaveRequestStatus.APPROVED, reviewer, comment, at);
    }

    public void reject(String reviewer, String comment, Instant at) {
        review(LeaveRequestStatus.REJECTED, reviewer, comment, at);
    }

    /**
     * A pending request is withdrawn at any time; an approved one only before its first day, the days of a leave
     * already started have been taken. Returns true when it was approved: its days go back to the balance.
     */
    public boolean cancel(LocalDate today) {
        boolean wasApproved = status == LeaveRequestStatus.APPROVED;
        if (!isPending() && !wasApproved) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Leave request %d is already %s".formatted(id, status));
        }
        if (wasApproved && !today.isBefore(startDate)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Leave request %d started on %s: it can no longer be cancelled".formatted(id, startDate));
        }
        status = LeaveRequestStatus.CANCELLED;
        return wasApproved;
    }

    private void review(LeaveRequestStatus decision, String reviewer, String comment, Instant at) {
        if (!isPending()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Leave request %d is already %s".formatted(id, status));
        }
        status = decision;
        reviewedBy = reviewer;
        reviewComment = comment;
        reviewedAt = at;
    }
}
