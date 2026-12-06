package com.monssef.paymentservice.auth;

import io.jsonwebtoken.Jwts;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;

/**
 * Signs the token payment-service sends to the /internal endpoints of the other services:
 * HS256 with SERVICE_TOKEN_SECRET, never the key of the user tokens: same claims (sub, role), with the role
 * SERVICE that no account ever gets, and that the other services only accept with this key.
 * Short-lived, and never given to a client.
 */
@Component
public class ServiceTokenProvider {

    public static final String SERVICE_ROLE = "SERVICE";
    private static final String SUBJECT = "payment-service";

    private final SecretKey key;
    private final Duration validity;

    public ServiceTokenProvider(@Value("${jwt.service-secret}") String secret,
                                @Value("${jwt.service-token-validity:5m}") Duration validity) {
        this.key = JwtKeys.serviceKey(secret, "SERVICE_TOKEN_SECRET");
        this.validity = validity;
    }

    public String token() {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(SUBJECT)
                .claim("role", SERVICE_ROLE)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(validity)))
                .signWith(key, Jwts.SIG.HS256)
                .compact();
    }
}
