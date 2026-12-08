package com.monssef.hrservice.leave;

public enum LeaveRequestStatus {
    PENDING,   // waiting for the direct manager or HR_ADMIN
    APPROVED,  // its days are taken from the balance
    REJECTED,
    CANCELLED  // by the employee or HR_ADMIN; an approved one gives its days back
}
