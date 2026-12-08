package com.monssef.hrservice.leave;

import com.monssef.hrservice.messaging.Outbox;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

/**
 * The events of the leave requests, read by notification-service (approved: an email to the employee).
 * A field is added without breaking a reader, never renamed or removed.
 */
@Component
@RequiredArgsConstructor
public class LeaveEvents {

    public static final String APPROVED = "leave.approved";

    private final Outbox outbox;

    // In the transaction of the approval: published only if it commits
    public void approved(LeaveRequest leave) {
        outbox.append(APPROVED, new LeaveApprovedEvent(
                leave.getId(),
                leave.getEmployee().getId(),
                leave.getEmployee().getEmployeeNumber(),
                leave.getEmployee().getEmail(),
                leave.getEmployee().getFirstName(),
                leave.getLeaveType().getCode(),
                leave.getLeaveType().getName(),
                leave.getStartDate(),
                leave.getEndDate(),
                leave.getDaysCount(),
                leave.getReviewedBy()));
    }

    public record LeaveApprovedEvent(Long leaveRequestId, Long employeeId, String employeeNumber, String employeeEmail,
                                     String employeeFirstName, String leaveTypeCode, String leaveTypeName,
                                     LocalDate startDate, LocalDate endDate, int daysCount, String reviewedBy) {
    }
}
