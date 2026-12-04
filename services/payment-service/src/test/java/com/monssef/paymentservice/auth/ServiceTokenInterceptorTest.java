package com.monssef.paymentservice.auth;

import com.monssef.paymentservice.support.TestTokens;
import feign.RequestTemplate;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

import java.time.Duration;
import java.util.Collection;

import static org.assertj.core.api.Assertions.assertThat;

class ServiceTokenInterceptorTest {

    private final ServiceTokenInterceptor interceptor =
            new ServiceTokenInterceptor(new ServiceTokenProvider(TestTokens.SERVICE_SECRET, Duration.ofMinutes(5)));

    @Test
    void apply_shouldAddABearerTokenWithTheServiceRole() {
        RequestTemplate request = new RequestTemplate();

        interceptor.apply(request);

        Collection<String> authorization = request.headers().get(HttpHeaders.AUTHORIZATION);
        assertThat(authorization).singleElement().asString().startsWith("Bearer ");
        Claims claims = new JwtService(TestTokens.PUBLIC_KEY, TestTokens.SERVICE_SECRET)
                .parseClaims(authorization.iterator().next().substring("Bearer ".length()));
        assertThat(claims.getSubject()).isEqualTo("payment-service");
        assertThat(claims.get("role", String.class)).isEqualTo("SERVICE");
    }

    @Test
    void apply_shouldSetOneAuthorizationHeaderPerCall() {
        RequestTemplate first = new RequestTemplate();
        RequestTemplate second = new RequestTemplate();

        interceptor.apply(first);
        interceptor.apply(second);

        // One header per call, never piled up on a reused template
        assertThat(first.headers().get(HttpHeaders.AUTHORIZATION)).hasSize(1);
        assertThat(second.headers().get(HttpHeaders.AUTHORIZATION)).hasSize(1);
    }
}
