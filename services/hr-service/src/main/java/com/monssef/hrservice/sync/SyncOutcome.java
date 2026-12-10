package com.monssef.hrservice.sync;

// What an upsert by employee number did to the record
public enum SyncOutcome {
    // A new record, with its onboarding checklist and employee.created
    CREATED,
    // An active record changed
    UPDATED,
    // Nothing to change, or the employee had already left on both sides
    UNCHANGED,
    // The employee left in SAP: their offboarding checklist and employee.terminated (changes included, if any)
    TERMINATED,
    // Unknown here and already left in SAP: not created, no welcome for someone who is gone
    SKIPPED
}
