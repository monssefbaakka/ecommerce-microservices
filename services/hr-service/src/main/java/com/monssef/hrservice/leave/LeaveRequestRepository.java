package com.monssef.hrservice.leave;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

public interface LeaveRequestRepository extends JpaRepository<LeaveRequest, Long> {

    // The requests of an employee in these statuses sharing a day with [start, end]
    @Query("""
            SELECT r FROM LeaveRequest r
            WHERE r.employee.id = :employeeId AND r.status IN :statuses
              AND r.startDate <= :end AND r.endDate >= :start
            ORDER BY r.startDate
            """)
    List<LeaveRequest> findOverlapping(@Param("employeeId") Long employeeId,
                                       @Param("statuses") Collection<LeaveRequestStatus> statuses,
                                       @Param("start") LocalDate start, @Param("end") LocalDate end);

    // Employee and type in the same query: the DTO shows their names. A null filter is left out
    @EntityGraph(attributePaths = {"employee", "leaveType"})
    @Query("""
            SELECT r FROM LeaveRequest r
            WHERE (:employeeId IS NULL OR r.employee.id = :employeeId)
              AND (:managerId IS NULL OR r.employee.manager.id = :managerId)
              AND (:status IS NULL OR r.status = :status)
            """)
    Page<LeaveRequest> search(@Param("employeeId") Long employeeId, @Param("managerId") Long managerId,
                              @Param("status") LeaveRequestStatus status, Pageable pageable);

    // Working days of a year that requests still waiting for a decision would take from a balance
    @Query(value = """
            SELECT COALESCE(SUM(d.days), 0) FROM leave_request_days d
            JOIN leave_requests r ON r.id = d.leave_request_id
            WHERE r.employee_id = :employeeId AND r.leave_type_id = :leaveTypeId AND r.status = 'PENDING'
              AND d.year = :year
            """, nativeQuery = true)
    int sumPendingDays(@Param("employeeId") Long employeeId, @Param("leaveTypeId") Long leaveTypeId,
                       @Param("year") int year);
}
