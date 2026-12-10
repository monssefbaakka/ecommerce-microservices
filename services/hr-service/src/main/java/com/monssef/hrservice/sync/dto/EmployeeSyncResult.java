package com.monssef.hrservice.sync.dto;

import com.monssef.hrservice.sync.SyncOutcome;

// employeeId: null when the employee was SKIPPED, never created
public record EmployeeSyncResult(Long employeeId, String employeeNumber, SyncOutcome outcome) {
}
