package com.monssef.paymentservice.auth;

import com.monssef.paymentservice.support.TestTokens;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Plain unit test: no Spring context
class JwtServiceTest {

    private final JwtService jwtService = new JwtService(TestTokens.PUBLIC_KEY, TestTokens.SERVICE_SECRET);

    @Test
    void parseClaims_shouldReadEmailAndRole_ofATokenOfAuthService() {
        String token = TestTokens.create("admin@example.com", "ADMIN");

        Claims claims = jwtService.parseClaims(token);
        assertThat(claims.getSubject()).isEqualTo("admin@example.com");
        assertThat(claims.get("role", String.class)).isEqualTo("ADMIN");
    }

    @Test
    void parseClaims_shouldReadAServiceToken() {
        String token = TestTokens.create("order-service", "SERVICE");

        Claims claims = jwtService.parseClaims(token);
        assertThat(claims.getSubject()).isEqualTo("order-service");
        assertThat(claims.get("role", String.class)).isEqualTo("SERVICE");
    }

    @Test
    void parseClaims_shouldReject_whenSignedWithAnotherRsaKey() {
        String token = TestTokens.withAnotherRsaKey("admin@example.com", "ADMIN");

        assertThatThrownBy(() -> jwtService.parseClaims(token))
                .isInstanceOf(JwtException.class);
    }

    // A leaked service key must not give an ADMIN (or any user) account
    @Test
    void parseClaims_shouldReject_aTokenSignedWithTheServiceKeyForAnotherRole() {
        String token = TestTokens.hmac(TestTokens.SERVICE_SECRET, "admin@example.com", "ADMIN", Duration.ofHours(1));

        assertThatThrownBy(() -> jwtService.parseClaims(token))
                .isInstanceOf(JwtException.class)
                .hasMessage("A token signed with the service key can only have the role SERVICE");
    }

    @Test
    void parseClaims_shouldReject_aUserTokenClaimingTheServiceRole() {
        String token = Jwts.builder()
                .subject("order-service")
                .claim("role", "SERVICE")
                .expiration(Date.from(Instant.now().plus(Duration.ofHours(1))))
                .signWith(TestTokens.privateKey(), Jwts.SIG.RS256)
                .compact();

        assertThatThrownBy(() -> jwtService.parseClaims(token))
                .isInstanceOf(JwtException.class)
                .hasMessage("auth-service never issues the role SERVICE");
    }

    @Test
    void parseClaims_shouldReject_aServiceTokenSignedWithAnotherSecret() {
        String token = TestTokens.hmac("b3RoZXItc2VjcmV0LW90aGVyLXNlY3JldC1vdGhlci0xMjM=",
                "order-service", "SERVICE", Duration.ofMinutes(5));

        assertThatThrownBy(() -> jwtService.parseClaims(token))
                .isInstanceOf(JwtException.class);
    }

    // The public key is public: used as an HMAC secret, it must not sign a token this service accepts
    @Test
    void parseClaims_shouldReject_anHmacTokenSignedWithThePublicKey() {
        String token = Jwts.builder()
                .subject("attacker@example.com")
                .claim("role", "ADMIN")
                .expiration(Date.from(Instant.now().plus(Duration.ofHours(1))))
                .signWith(Keys.hmacShaKeyFor(Base64.getDecoder().decode(TestTokens.PUBLIC_KEY)), Jwts.SIG.HS512)
                .compact();

        assertThatThrownBy(() -> jwtService.parseClaims(token))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void parseClaims_shouldReject_anUnsignedToken() {
        String token = Jwts.builder()
                .subject("attacker@example.com")
                .claim("role", "ADMIN")
                .expiration(Date.from(Instant.now().plus(Duration.ofHours(1))))
                .compact();

        assertThatThrownBy(() -> jwtService.parseClaims(token))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void parseClaims_shouldReject_whenExpired() {
        String token = TestTokens.create("admin@example.com", "ADMIN", Duration.ofMinutes(-5));

        assertThatThrownBy(() -> jwtService.parseClaims(token))
                .isInstanceOf(ExpiredJwtException.class);
    }

    @Test
    void constructor_shouldAcceptAPemPublicKey() {
        String pem = "-----BEGIN PUBLIC KEY-----\n"
                + TestTokens.PUBLIC_KEY.replaceAll("(.{64})", "$1\n")
                + "\n-----END PUBLIC KEY-----\n";

        Claims claims = new JwtService(pem, TestTokens.SERVICE_SECRET)
                .parseClaims(TestTokens.create("john@example.com", "USER"));
        assertThat(claims.getSubject()).isEqualTo("john@example.com");
    }

    @Test
    void constructor_shouldNameTheVariable_whenThePublicKeyCannotBeRead() {
        assertThatThrownBy(() -> new JwtService("bm90IGEga2V5", TestTokens.SERVICE_SECRET))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("JWT_PUBLIC_KEY is not an RSA public key in X.509 format");
    }

    @Test
    void constructor_shouldReject_aServiceSecretShorterThan256Bits() {
        assertThatThrownBy(() -> new JwtService(TestTokens.PUBLIC_KEY, "c2hvcnQta2V5")) // "short-key"
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("SERVICE_TOKEN_SECRET is 72 bits: 256 bits at least (openssl rand -base64 32)");
    }
}
