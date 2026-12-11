package com.monssef.hrsyncservice.synclog;

public enum SyncDirection {
    // The employees of SAP SuccessFactors written into hr-service
    SAP_TO_HR,
    // A new hire of hr-service written into SAP SuccessFactors
    HR_TO_SAP
}
