package com.monssef.hrsyncservice.sap;

/**
 * SAP SuccessFactors answered, and refused what was sent (a 4xx, or an entity in ERROR in the answer of an upsert):
 * a problem with the data, not with SAP. Sending it again would give the same answer.
 */
public class SapRejectedException extends RuntimeException {

    public SapRejectedException(String message) {
        super(message);
    }
}
