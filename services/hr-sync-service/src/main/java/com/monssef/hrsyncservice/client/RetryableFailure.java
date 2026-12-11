package com.monssef.hrsyncservice.client;

import feign.FeignException;

import java.net.SocketTimeoutException;
import java.util.function.Predicate;

/**
 * Which failed calls to hr-service are sent again. They are idempotent, so any failure that may be short-lived is
 * retried: connection refused or dropped, 5xx, no instance in Eureka yet (the decoder gives a
 * ServiceUnavailableException for those).
 * Not a timeout: a service that hangs would hang again, and three attempts would hold the import three times as
 * long. Not a 400 / 404 / 409 either: that is an answer about the employee sent.
 * Named in application.yml (retry-exception-predicate), built by Resilience4j.
 */
public class RetryableFailure implements Predicate<Throwable> {

    @Override
    public boolean test(Throwable failure) {
        if (failure instanceof ServiceUnavailableException) {
            return true;
        }
        return failure instanceof FeignException && !Causes.contain(failure, SocketTimeoutException.class);
    }
}
