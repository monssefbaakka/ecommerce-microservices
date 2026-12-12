package com.monssef.hrsyncservice.client;

import com.monssef.hrsyncservice.support.FeignFailures;
import feign.FeignException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// Real circuit breaker and retries, with a small window and no wait: the HTTP side is tested against WireMock
@ExtendWith(MockitoExtension.class)
class RemoteCallsTest {

    private final CircuitBreaker breaker = CircuitBreaker.of("hr-service", CircuitBreakerConfig.custom()
            .slidingWindowSize(4)
            .minimumNumberOfCalls(4)
            .failureRateThreshold(50)
            .waitDurationInOpenState(Duration.ofMinutes(1))
            .recordExceptions(FeignException.class, ServiceUnavailableException.class)
            .build());

    private final RemoteCalls calls = new RemoteCalls("HR service", breaker, Retry.of("hr-service",
            RetryConfig.custom()
                    .maxAttempts(3)
                    .waitDuration(Duration.ofMillis(1))
                    .retryOnException(new RetryableFailure())
                    .build()));

    @Mock
    private Supplier<String> call;

    @Test
    void call_shouldReturnTheAnswer() {
        when(call.get()).thenReturn("answer");

        assertThat(calls.call(call)).isEqualTo("answer");
    }

    @Test
    void call_shouldSendAgain_afterAShortLivedFailure() {
        when(call.get()).thenThrow(new ServiceUnavailableException("HR service")).thenReturn("answer");

        assertThat(calls.call(call)).isEqualTo("answer");
        verify(call, times(2)).get();
    }

    @Test
    void call_shouldSendAgain_evenWhenTheRequestMayHaveBeenReceived() {
        // The upsert is idempotent: received twice, the second one is UNCHANGED
        when(call.get()).thenThrow(FeignFailures.connectionReset()).thenReturn("answer");

        assertThat(calls.call(call)).isEqualTo("answer");
        verify(call, times(2)).get();
    }

    @Test
    void call_shouldGiveUpAfterThreeAttempts_with503() {
        when(call.get()).thenThrow(FeignFailures.connectionRefused());

        assertUnavailable(() -> calls.call(call));
        verify(call, times(3)).get();
    }

    @Test
    void call_shouldNotSendAgain_afterATimeout() {
        when(call.get()).thenThrow(FeignFailures.readTimeout());

        assertUnavailable(() -> calls.call(call));
        verify(call).get();
    }

    @Test
    void call_shouldPassOnA409Untouched_withoutSendingAgain() {
        ResponseStatusException conflict = new ResponseStatusException(HttpStatus.CONFLICT, "Manager E001 is not known yet");
        when(call.get()).thenThrow(conflict);

        assertThatThrownBy(() -> calls.call(call)).isSameAs(conflict);
        verify(call).get();
    }

    @Test
    void circuitBreaker_shouldOpenWhenHalfTheCallsFail_andThenNotCallHrServiceAtAll() {
        Supplier<String> failing = () -> {
            throw FeignFailures.readTimeout();
        };
        for (int i = 0; i < 4; i++) {
            assertUnavailable(() -> calls.call(failing));
        }
        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);

        assertUnavailable(() -> calls.call(call));
        verifyNoInteractions(call);
    }

    @Test
    void circuitBreaker_shouldCountACallOnce_afterItsRetries() {
        when(call.get()).thenThrow(FeignFailures.connectionRefused());

        for (int i = 0; i < 3; i++) {
            assertUnavailable(() -> calls.call(call));
        }
        // 9 failed attempts, but only 3 failed calls: not enough to judge yet
        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.CLOSED);

        assertUnavailable(() -> calls.call(call));
        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);
        verify(call, times(12)).get();
    }

    @Test
    void circuitBreaker_shouldStayClosed_onAnswersAboutTheEmployees() {
        // A manager not known yet is an answer: hr-service works fine
        Supplier<String> conflict = () -> {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Manager E001 is not known yet");
        };
        for (int i = 0; i < 10; i++) {
            assertThatThrownBy(() -> calls.call(conflict)).isInstanceOf(ResponseStatusException.class);
        }

        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.CLOSED);
    }

    private static void assertUnavailable(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call)
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("HR service unavailable");
    }
}
