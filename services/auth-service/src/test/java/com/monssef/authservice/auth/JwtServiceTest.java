package com.monssef.authservice.auth;

import com.monssef.authservice.support.TestKeys;
import com.monssef.authservice.user.Role;
import com.monssef.authservice.user.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;

import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Plain unit test: no Spring context
class JwtServiceTest {

    // Public half of TestKeys.PRIVATE_KEY, X.509, Base64: what the other services get as JWT_PUBLIC_KEY
    private static final String PUBLIC_KEY = TestKeys.PUBLIC_KEY;

    private final JwtService jwtService = new JwtService(TestKeys.PRIVATE_KEY, Duration.ofHours(1));

    @Test
    void generateToken_shouldContainEmailRoleAndExpiration() {
        String token = jwtService.generateToken(user("john@example.com", Role.USER));

        Claims claims = jwtService.parseClaims(token);
        assertThat(claims.getSubject()).isEqualTo("john@example.com");
        assertThat(claims.get("role", String.class)).isEqualTo("USER");
        assertThat(claims.getExpiration().getTime() - claims.getIssuedAt().getTime())
                .isEqualTo(Duration.ofHours(1).toMillis());
    }

    @Test
    void generateToken_shouldCarryTheEmployeeRole() {
        String token = jwtService.generateToken(user("staff@example.com", Role.EMPLOYEE));

        assertThat(jwtService.parseClaims(token).get("role", String.class)).isEqualTo("EMPLOYEE");
    }

    @Test
    void generateToken_shouldBeSignedWithRs256() {
        String token = jwtService.generateToken(user("john@example.com", Role.USER));

        String header = new String(Base64.getUrlDecoder().decode(token.substring(0, token.indexOf('.'))));
        assertThat(header).contains("\"alg\":\"RS256\"");
    }

    // The other services check the tokens on their own, with the public key only, and read "sub" and "role"
    @Test
    void generateToken_shouldBeReadableWithThePublicKeyAlone() throws Exception {
        String token = jwtService.generateToken(user("admin@example.com", Role.ADMIN));

        Claims claims = Jwts.parser()
                .verifyWith(publicKey(PUBLIC_KEY))
                .build()
                .parseSignedClaims(token)
                .getPayload();
        assertThat(claims.getSubject()).isEqualTo("admin@example.com");
        assertThat(claims.get("role", String.class)).isEqualTo("ADMIN");
    }

    @Test
    void parseClaims_shouldReject_whenSignedWithAnotherKey() {
        JwtService otherService = new JwtService(
                TestKeys.privateKeyText(TestKeys.otherKeyPair(2048)), Duration.ofHours(1));
        String token = otherService.generateToken(user("john@example.com", Role.USER));

        assertThatThrownBy(() -> jwtService.parseClaims(token))
                .isInstanceOf(JwtException.class);
    }

    // The public key is public: used as an HMAC secret, it must not sign a token this service accepts
    @Test
    void parseClaims_shouldReject_anHmacTokenSignedWithThePublicKey() {
        String token = Jwts.builder()
                .subject("attacker@example.com")
                .claim("role", "ADMIN")
                .expiration(Date.from(Instant.now().plusSeconds(60)))
                .signWith(Keys.hmacShaKeyFor(Base64.getDecoder().decode(PUBLIC_KEY)))
                .compact();

        assertThatThrownBy(() -> jwtService.parseClaims(token))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void parseClaims_shouldReject_anUnsignedToken() {
        String token = Jwts.builder()
                .subject("attacker@example.com")
                .claim("role", "ADMIN")
                .expiration(Date.from(Instant.now().plusSeconds(60)))
                .compact();

        assertThatThrownBy(() -> jwtService.parseClaims(token))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void parseClaims_shouldReject_whenExpired() {
        JwtService expiredService = new JwtService(TestKeys.PRIVATE_KEY, Duration.ofMinutes(-5));
        String token = expiredService.generateToken(user("john@example.com", Role.USER));

        assertThatThrownBy(() -> jwtService.parseClaims(token))
                .isInstanceOf(ExpiredJwtException.class);
    }

    @Test
    void constructor_shouldAcceptAPemKey() {
        String pem = "-----BEGIN PRIVATE KEY-----\n"
                + TestKeys.PRIVATE_KEY.replaceAll("(.{64})", "$1\n")
                + "\n-----END PRIVATE KEY-----\n";
        String token = new JwtService(pem, Duration.ofHours(1)).generateToken(user("john@example.com", Role.USER));

        assertThat(jwtService.parseClaims(token).getSubject()).isEqualTo("john@example.com");
    }

    @Test
    void constructor_shouldRefuseAKeyShorterThan2048Bits() {
        String weakKey = TestKeys.privateKeyText(TestKeys.otherKeyPair(1024));

        assertThatThrownBy(() -> new JwtService(weakKey, Duration.ofHours(1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("JWT_PRIVATE_KEY is a 1024-bit RSA key: 2048 bits at least");
    }

    @Test
    void constructor_shouldNameTheVariable_whenTheKeyCannotBeRead() {
        assertThatThrownBy(() -> new JwtService("bm90IGEga2V5", Duration.ofHours(1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("JWT_PRIVATE_KEY is not an RSA private key in PKCS#8 format");
    }

    private static PublicKey publicKey(String base64) throws Exception {
        return KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(base64)));
    }

    private User user(String email, Role role) {
        User user = new User();
        user.setEmail(email);
        user.setRole(role);
        return user;
    }
}
