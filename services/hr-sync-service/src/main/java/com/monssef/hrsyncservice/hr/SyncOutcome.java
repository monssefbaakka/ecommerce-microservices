package com.monssef.hrsyncservice.hr;

// What hr-service did with an employee sent to it: the same values as its own SyncOutcome
public enum SyncOutcome {
    // A new record, with its onboarding checklist and employee.created
    CREATED,
    // An active record changed
    UPDATED,
    // Nothing to change, or the employee had already left on both sides
    UNCHANGED,
    // The employee left in SAP: terminated in hr-service too
    TERMINATED,
    // Unknown in hr-service and already left in SAP: not created
    SKIPPED
}
