package com.monssef.hrsyncservice.client;

import com.monssef.hrsyncservice.support.FeignFailures;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;

class RetryableFailureTest {

    private final RetryableFailure retryable = new RetryableFailure();

    @Test
    void shouldRetry_whenTheConnectionIsRefusedOrDropped() {
        // The upsert is idempotent: even a request that may have been received is sent again
        assertThat(retryable.test(FeignFailures.connectionRefused())).isTrue();
        assertThat(retryable.test(FeignFailures.unknownHost())).isTrue();
        assertThat(retryable.test(FeignFailures.connectionReset())).isTrue();
    }

    @Test
    void shouldRetry_whenHrServiceFailsOrIsNotRegistered() {
        // What the decoder gives for a 5xx or the 503 of the LoadBalancer
        assertThat(retryable.test(new ServiceUnavailableException("HR service"))).isTrue();
    }

    @Test
    void shouldNotRetry_aTimeout() {
        // Three attempts would hold the import for three read timeouts on each employee
        assertThat(retryable.test(FeignFailures.readTimeout())).isFalse();
    }

    @Test
    void shouldNotRetry_anAnswerAboutTheEmployee() {
        assertThat(retryable.test(new ResponseStatusException(HttpStatus.BAD_REQUEST, "L'email est invalide"))).isFalse();
        assertThat(retryable.test(new ResponseStatusException(HttpStatus.CONFLICT, "Manager E001 is not known yet")))
                .isFalse();
    }

    @Test
    void shouldNotRetry_aBugOfThisService() {
        assertThat(retryable.test(new IllegalStateException("bug"))).isFalse();
    }
}
