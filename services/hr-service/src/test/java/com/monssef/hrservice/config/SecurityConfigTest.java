package com.monssef.hrservice.config;

import com.monssef.hrservice.auth.JwtService;
import com.monssef.hrservice.support.TestTokens;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.time.Instant;
import java.util.Date;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * End-to-end checks of the security rules with real signed JWTs: the token goes through the whole
 * chain (header -> JwtAuthenticationFilter -> SecurityConfig rules), in front of a fake controller.
 */
@WebMvcTest(SecurityConfigTest.FakeController.class)
@Import({SecurityConfig.class, JwtService.class, SecurityConfigTest.FakeController.class}) // real JwtService
@TestPropertySource(properties = {"jwt.public-key=" + TestTokens.PUBLIC_KEY,
        "jwt.service-secret=" + TestTokens.SERVICE_SECRET})
class SecurityConfigTest {

    @Autowired
    private MockMvc mockMvc;

    // --- A valid user token opens /api/hr ---

    @Test
    void hrEndpoint_shouldReturn200_whenTokenIsValid() throws Exception {
        callHr("Bearer " + TestTokens.create("hr@example.com", "HR_ADMIN"))
                .andExpect(status().isOk());
    }

    // --- A rejected token: always 401, never reaches the controller ---

    @Test
    void hrEndpoint_shouldReturn401_whenAnonymous() throws Exception {
        assertUnauthorized(mockMvc.perform(get("/api/hr/ping")));
    }

    @Test
    void hrEndpoint_shouldReturn401_whenTokenIsMalformed() throws Exception {
        assertUnauthorized(callHr("Bearer not-a-jwt"));
    }

    @Test
    void hrEndpoint_shouldReturn401_whenTokenIsExpired() throws Exception {
        String token = TestTokens.create("hr@example.com", "HR_ADMIN", Duration.ofSeconds(-1));

        assertUnauthorized(callHr("Bearer " + token));
    }

    @Test
    void hrEndpoint_shouldReturn401_whenTokenIsSignedWithAnotherKey() throws Exception {
        // Forged HR_ADMIN token: right format, wrong signature
        String token = TestTokens.withAnotherRsaKey("hr@example.com", "HR_ADMIN");

        assertUnauthorized(callHr("Bearer " + token));
    }

    // The key of the SERVICE tokens is shared between services: it must not make a user
    @Test
    void hrEndpoint_shouldReturn401_whenAUserTokenIsSignedWithTheServiceKey() throws Exception {
        String token = TestTokens.hmac(TestTokens.SERVICE_SECRET, "hr@example.com", "HR_ADMIN", Duration.ofHours(1));

        assertUnauthorized(callHr("Bearer " + token));
    }

    @Test
    void hrEndpoint_shouldReturn401_whenRoleClaimIsMissing() throws Exception {
        // Valid signature, but the filter needs both the subject and the role
        String token = Jwts.builder()
                .subject("hr@example.com")
                .expiration(Date.from(Instant.now().plus(Duration.ofHours(1))))
                .signWith(TestTokens.privateKey(), Jwts.SIG.RS256)
                .compact();

        assertUnauthorized(callHr("Bearer " + token));
    }

    @Test
    void hrEndpoint_shouldReturn401_whenBearerPrefixIsMissing() throws Exception {
        assertUnauthorized(callHr(TestTokens.create("hr@example.com", "HR_ADMIN")));
    }

    // --- /internal is for the other services only ---

    @Test
    void internalEndpoint_shouldReturn403_forAUserToken() throws Exception {
        mockMvc.perform(get("/internal/ping")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TestTokens.create("hr@example.com", "HR_ADMIN")))
                .andExpect(status().isForbidden());
    }

    @Test
    void internalEndpoint_shouldReturn200_forAServiceToken() throws Exception {
        String token = TestTokens.hmac(TestTokens.SERVICE_SECRET, "hr-sync-service", "SERVICE", Duration.ofMinutes(5));

        mockMvc.perform(get("/internal/ping").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk());
    }

    // --- Stateless ---

    @Test
    void shouldNotCreateSession_whenAuthenticatedWithToken() throws Exception {
        callHr("Bearer " + TestTokens.create("hr@example.com", "HR_ADMIN"))
                .andExpect(status().isOk())
                .andExpect(request().sessionAttributeDoesNotExist("SPRING_SECURITY_CONTEXT"))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
    }

    private ResultActions callHr(String authorization) throws Exception {
        return mockMvc.perform(get("/api/hr/ping").header(HttpHeaders.AUTHORIZATION, authorization));
    }

    private void assertUnauthorized(ResultActions result) throws Exception {
        result.andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Authentication required"))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("pong"))));
    }

    @RestController
    static class FakeController {

        @GetMapping("/api/hr/ping")
        String hr() {
            return "pong";
        }

        @GetMapping("/internal/ping")
        String internal() {
            return "pong";
        }
    }
}
