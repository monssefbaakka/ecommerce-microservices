package com.monssef.authservice.auth;

import com.monssef.authservice.user.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;

/**
 * Issues the tokens of the whole platform, signed with RS256. Only this service holds the private key
 * (JWT_PRIVATE_KEY): the other services check the tokens with the public key (JWT_PUBLIC_KEY), which cannot
 * sign one. They read the same claims (sub = email, role).
 */
@Service
public class JwtService {

    private final RSAPrivateKey privateKey;
    private final RSAPublicKey publicKey;
    private final Duration expiration;

    public JwtService(@Value("${jwt.private-key}") String privateKey,
                      @Value("${jwt.expiration}") Duration expiration) {
        var key = RsaKeys.privateKey(privateKey, "JWT_PRIVATE_KEY");
        this.privateKey = key;
        this.publicKey = RsaKeys.publicKeyOf(key);
        this.expiration = expiration;
    }

    public String generateToken(User user) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(user.getEmail())
                .claim("role", user.getRole().name())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(expiration)))
                .signWith(privateKey, Jwts.SIG.RS256)
                .compact();
    }

    /**
     * Checks the signature and the expiration date, then returns the claims. Only an RSA signature made with the
     * private key of this service passes: an HMAC or unsigned token is refused.
     *
     * @throws JwtException if the token is invalid, tampered or expired
     */
    public Claims parseClaims(String token) {
        return Jwts.parser()
                .verifyWith(publicKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public Duration getExpiration() {
        return expiration;
    }
}
