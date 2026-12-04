package com.monssef.paymentservice.auth;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.JwsHeader;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.LocatorAdapter;
import io.jsonwebtoken.UnsupportedJwtException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.security.Key;
import java.security.interfaces.RSAPublicKey;

/**
 * Only checks the tokens, two kinds of them, each with its own key:
 * <ul>
 *   <li>a user's, issued by auth-service: RS256, checked with its public key (JWT_PUBLIC_KEY), which cannot sign;</li>
 *   <li>a service's, for /internal/**: HS256 with SERVICE_TOKEN_SECRET, held by the services that call each other.</li>
 * </ul>
 * Each key only vouches for its own kind: an HS256 token must have the role SERVICE, an RS256 one must not. A
 * leaked SERVICE_TOKEN_SECRET opens /internal/** (not routed by the gateway), never an ADMIN account.
 * Both carry the same claims: sub (email or service name) and role.
 */
@Service
public class JwtService {

    private static final String USER_ALGORITHM = Jwts.SIG.RS256.getId();
    private static final String SERVICE_ALGORITHM = Jwts.SIG.HS256.getId();
    private static final String SERVICE_ROLE = "SERVICE";

    private final JwtParser parser;

    public JwtService(@Value("${jwt.public-key}") String publicKey,
                      @Value("${jwt.service-secret}") String serviceSecret) {
        RSAPublicKey userKey = JwtKeys.publicKey(publicKey, "JWT_PUBLIC_KEY");
        SecretKey serviceKey = JwtKeys.serviceKey(serviceSecret, "SERVICE_TOKEN_SECRET");
        this.parser = Jwts.parser()
                // The key follows the "alg" of the header, and only these two: any other (none, HS512,
                // RS256 with another key...) fails
                .keyLocator(new LocatorAdapter<Key>() {
                    @Override
                    protected Key locate(JwsHeader header) {
                        if (USER_ALGORITHM.equals(header.getAlgorithm())) {
                            return userKey;
                        }
                        if (SERVICE_ALGORITHM.equals(header.getAlgorithm())) {
                            return serviceKey;
                        }
                        throw new UnsupportedJwtException("Algorithm not accepted: " + header.getAlgorithm());
                    }
                })
                .build();
    }

    /**
     * Checks the signature, the expiration date and that the role matches the key, then returns the claims.
     *
     * @throws JwtException if the token is invalid, tampered, expired, or its role does not match its key
     */
    public Claims parseClaims(String token) {
        Jws<Claims> jws = parser.parseSignedClaims(token);
        Claims claims = jws.getPayload();
        boolean signedByAService = SERVICE_ALGORITHM.equals(jws.getHeader().getAlgorithm());
        boolean serviceRole = SERVICE_ROLE.equals(claims.get("role", String.class));
        if (signedByAService && !serviceRole) {
            throw new JwtException("A token signed with the service key can only have the role SERVICE");
        }
        if (!signedByAService && serviceRole) {
            throw new JwtException("auth-service never issues the role SERVICE");
        }
        return claims;
    }
}
