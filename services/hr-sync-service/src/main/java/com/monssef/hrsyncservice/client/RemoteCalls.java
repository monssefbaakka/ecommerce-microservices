package com.monssef.hrsyncservice.client;

import feign.FeignException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.retry.Retry;
import lombok.extern.slf4j.Slf4j;

import java.util.function.Supplier;

/**
 * Every call to hr-service goes through here: a circuit breaker around a retry around the call.
 * - The circuit breaker counts a call once, after its retries. Once it is open, the calls fail at once with a 503,
 *   without any attempt or timeout, until it lets a few calls through to test the service again: an import of
 *   hundreds of employees then stops quickly instead of waiting for a timeout on each of them.
 * - The calls are idempotent (PUT of an employee by number: sent twice, UNCHANGED the second time), so any
 *   short-lived failure is sent again, a write included.
 * A 400 / 404 / 409 of hr-service goes through untouched; any other failure ends as a 503.
 */
@Slf4j
public class RemoteCalls {

    private final String service;
    private final CircuitBreaker breaker;
    private final Retry retry;

    // service: the name shown in the 503 message, e.g. "HR service"
    public RemoteCalls(String service, CircuitBreaker breaker, Retry retry) {
        this.service = service;
        this.breaker = breaker;
        this.retry = retry;
        logEvents();
    }

    public <T> T call(Supplier<T> call) {
        Supplier<T> guarded = CircuitBreaker.decorateSupplier(breaker, Retry.decorateSupplier(retry, call));
        try {
            return guarded.get();
        } catch (CallNotPermittedException e) {
            log.warn("{} not called: its circuit breaker is {}", breaker.getName(), breaker.getState());
            throw new ServiceUnavailableException(service);
        } catch (FeignException e) {
            // Connection refused, timeout or unreadable answer. The error answers are already turned
            // into a ResponseStatusException by the decoder, and go through untouched
            log.warn("{} call failed: {}", breaker.getName(), e.getMessage());
            throw new ServiceUnavailableException(service);
        }
    }

    // One line when the circuit breaker opens or closes, one per attempt sent again
    private void logEvents() {
        breaker.getEventPublisher().onStateTransition(event -> log.warn("Circuit breaker of {}: {}",
                event.getCircuitBreakerName(), event.getStateTransition()));
        retry.getEventPublisher().onRetry(event -> log.info("{}: attempt {} failed, sent again in {} ms ({})",
                event.getName(), event.getNumberOfRetryAttempts(), event.getWaitInterval().toMillis(),
                event.getLastThrowable().getMessage()));
    }
}
