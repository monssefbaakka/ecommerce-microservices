package com.monssef.hrsyncservice.synclog;

public enum SyncStatus {
    RUNNING,
    // Every employee read was written
    SUCCESS,
    // Finished, but some employees failed: listed in the errors
    PARTIAL,
    // Stopped before the end: SAP or hr-service unavailable, see the message
    FAILED
}
