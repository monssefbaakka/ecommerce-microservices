package com.monssef.hrsyncservice.sap;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;

import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;

import static org.assertj.core.api.Assertions.assertThat;

class SapRetryableTest {

    private final SapRetryable retryable = new SapRetryable();

    @Test
    void shouldRetry_whenSapFailsOrAsksToSlowDown() {
        assertThat(retryable.test(HttpServerErrorException.create(HttpStatus.BAD_GATEWAY, "", HttpHeaders.EMPTY, null, null)))
                .isTrue();
        assertThat(retryable.test(HttpClientErrorException.create(HttpStatus.TOO_MANY_REQUESTS, "", HttpHeaders.EMPTY,
                null, null))).isTrue();
    }

    @Test
    void shouldRetry_whenTheConnectionIsRefusedOrDropped() {
        assertThat(retryable.test(new ResourceAccessException("I/O error", new ConnectException("refused")))).isTrue();
        assertThat(retryable.test(new ResourceAccessException("I/O error", new IOException("reset")))).isTrue();
    }

    @Test
    void shouldNotRetry_aTimeout() {
        assertThat(retryable.test(new ResourceAccessException("I/O error", new HttpTimeoutException("timed out"))))
                .isFalse();
        assertThat(retryable.test(new ResourceAccessException("I/O error", new SocketTimeoutException("timed out"))))
                .isFalse();
    }

    @Test
    void shouldNotRetry_anAnswerAboutWhatWasSent() {
        assertThat(retryable.test(HttpClientErrorException.create(HttpStatus.BAD_REQUEST, "", HttpHeaders.EMPTY, null,
                null))).isFalse();
        assertThat(retryable.test(new SapRejectedException("refused"))).isFalse();
    }
}
