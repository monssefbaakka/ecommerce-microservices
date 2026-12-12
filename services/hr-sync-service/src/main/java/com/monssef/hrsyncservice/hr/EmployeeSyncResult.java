package com.monssef.hrsyncservice.hr;

// The answer of hr-service. employeeId: null when the employee was SKIPPED, never created
public record EmployeeSyncResult(Long employeeId, String employeeNumber, SyncOutcome outcome) {
}
