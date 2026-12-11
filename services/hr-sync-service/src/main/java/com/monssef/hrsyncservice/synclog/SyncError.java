package com.monssef.hrsyncservice.synclog;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

// An employee a synchronisation could not write. employeeNumber: null when SAP did not even give one
@Embeddable
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class SyncError {

    @Column(length = 50)
    private String employeeNumber;

    @Column(nullable = false, length = 1000)
    private String message;
}
