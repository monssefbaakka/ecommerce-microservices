package com.monssef.hrsyncservice.sap;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.retry.Retry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.util.function.Supplier;

/**
 * Every call to SAP SuccessFactors goes through here: a circuit breaker around a retry around the call, like the
 * calls to hr-service. Once SAP is seen down, an import stops at once instead of waiting for a timeout on each page,
 * and the new hires wait in their queue.
 * What comes out: the answer, a SapRejectedException when SAP refused what was sent (4xx), a SapUnavailableException
 * for anything else (no answer, 5xx, 429, credentials refused, circuit breaker open).
 */
@Slf4j
public class SapCalls {

    private static final int BODY_EXCERPT = 300; // enough for the message of SAP, never a whole page in the logs

    private final CircuitBreaker breaker;
    private final Retry retry;

    public SapCalls(CircuitBreaker breaker, Retry retry) {
        this.breaker = breaker;
        this.retry = retry;
        breaker.getEventPublisher().onStateTransition(event -> log.warn("Circuit breaker of {}: {}",
                event.getCircuitBreakerName(), event.getStateTransition()));
        retry.getEventPublisher().onRetry(event -> log.info("{}: attempt {} failed, sent again in {} ms ({})",
                event.getName(), event.getNumberOfRetryAttempts(), event.getWaitInterval().toMillis(),
                event.getLastThrowable().getMessage()));
    }

    // what: for the logs and the messages, e.g. "GET EmpEmployment"
    public <T> T call(String what, Supplier<T> call) {
        Supplier<T> guarded = CircuitBreaker.decorateSupplier(breaker, Retry.decorateSupplier(retry, call));
        try {
            return guarded.get();
        } catch (CallNotPermittedException e) {
            log.warn("SAP not called for {}: its circuit breaker is {}", what, breaker.getState());
            throw new SapUnavailableException("circuit breaker " + breaker.getState());
        } catch (RestClientResponseException e) {
            HttpStatus status = HttpStatus.resolve(e.getStatusCode().value());
            String body = excerpt(e.getResponseBodyAsString());
            if (e.getStatusCode().is4xxClientError() && status != HttpStatus.UNAUTHORIZED
                    && status != HttpStatus.FORBIDDEN && status != HttpStatus.TOO_MANY_REQUESTS) {
                throw new SapRejectedException("%s refused by SAP (%d): %s".formatted(what, e.getStatusCode().value(), body));
            }
            // 401 / 403 even with a new token: the credentials or the permissions of the technical user are wrong
            log.warn("{} failed: SAP answered {} {}", what, e.getStatusCode().value(), body);
            throw new SapUnavailableException(what + " answered " + e.getStatusCode().value());
        } catch (RestClientException e) {
            log.warn("{} failed: {}", what, e.getMessage());
            throw new SapUnavailableException(what + " did not answer");
        }
    }

    private static String excerpt(String body) {
        if (body == null) {
            return "";
        }
        String oneLine = body.replaceAll("\\s+", " ").trim();
        return oneLine.length() <= BODY_EXCERPT ? oneLine : oneLine.substring(0, BODY_EXCERPT) + "...";
    }
}
