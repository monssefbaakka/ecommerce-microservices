package com.monssef.hrsyncservice.synclog;

public enum SyncTrigger {
    // The nightly import (sync.import.cron)
    SCHEDULED,
    // Started by an HR_ADMIN: POST /api/sync/import
    MANUAL,
    // An event of hr-service (employee.created)
    EVENT
}
