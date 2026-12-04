package com.monssef.paymentservice.auth;

import com.monssef.paymentservice.support.TestTokens;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

// Plain unit test: the token is read back by a JwtService, like order-service does with the same keys
class ServiceTokenProviderTest {

    private final ServiceTokenProvider provider = new ServiceTokenProvider(TestTokens.SERVICE_SECRET, Duration.ofMinutes(5));

    @Test
    void token_shouldCarryServiceRoleAndPaymentServiceSubject() {
        Claims claims = parse(provider.token());

        assertThat(claims.getSubject()).isEqualTo("payment-service");
        assertThat(claims.get("role", String.class)).isEqualTo("SERVICE");
    }

    @Test
    void token_shouldBeShortLived() {
        Claims claims = parse(provider.token());

        assertThat(claims.getExpiration().toInstant())
                .isCloseTo(Instant.now().plus(Duration.ofMinutes(5)), within(Duration.ofSeconds(5)));
    }

    private Claims parse(String token) {
        return new JwtService(TestTokens.PUBLIC_KEY, TestTokens.SERVICE_SECRET).parseClaims(token);
    }
}
