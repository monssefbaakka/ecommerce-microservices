package com.monssef.hrsyncservice.sap;

import com.monssef.hrsyncservice.client.Causes;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;

import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.util.function.Predicate;

/**
 * Which failed calls to SAP SuccessFactors are sent again. Every call is a read or an upsert (the same entities sent
 * twice give the same result), so any failure that may be short-lived is retried: connection refused or dropped,
 * 5xx, 429 (SuccessFactors limits the calls of a tenant).
 * Not a timeout: SAP slow once is slow again, and the import would wait three times as long. Not another 4xx either:
 * an answer about what was sent.
 * Named in application.yml (retry-exception-predicate), built by Resilience4j.
 */
public class SapRetryable implements Predicate<Throwable> {

    @Override
    public boolean test(Throwable failure) {
        if (failure instanceof HttpServerErrorException || failure instanceof HttpClientErrorException.TooManyRequests) {
            return true;
        }
        return failure instanceof ResourceAccessException
                && !Causes.contain(failure, SocketTimeoutException.class, HttpTimeoutException.class);
    }
}
