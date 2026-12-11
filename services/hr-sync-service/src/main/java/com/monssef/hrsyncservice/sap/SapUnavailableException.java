package com.monssef.hrsyncservice.sap;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

// 503: SAP SuccessFactors did not answer, failed (5xx, 429), refused our credentials, or its circuit breaker is open
public class SapUnavailableException extends ResponseStatusException {

    public SapUnavailableException(String detail) {
        super(HttpStatus.SERVICE_UNAVAILABLE, "SAP SuccessFactors unavailable: " + detail);
    }
}
