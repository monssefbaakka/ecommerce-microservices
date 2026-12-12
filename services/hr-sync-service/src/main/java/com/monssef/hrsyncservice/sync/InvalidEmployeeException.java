package com.monssef.hrsyncservice.sync;

// An employee of SAP that cannot be sent to hr-service as it is (a missing email, an unknown department...)
public class InvalidEmployeeException extends RuntimeException {

    public InvalidEmployeeException(String message) {
        super(message);
    }
}
