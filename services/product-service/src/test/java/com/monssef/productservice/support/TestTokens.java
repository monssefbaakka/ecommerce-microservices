package com.monssef.productservice.support;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;

import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;

/**
 * Signs tokens the way the platform does (sub, role, iat, exp): this service has no login endpoint, its tests
 * write their own. A SERVICE token the way a service signs it (HS256, SERVICE_TOKEN_SECRET), any other role the
 * way auth-service does (RS256, its private key). Test keys only, public on GitHub.
 */
public final class TestTokens {

    // 2048-bit RSA key pair of the tests: the private key signs like auth-service, the public key is
    // jwt.public-key of src/test/resources/config/application.yml
    public static final String PRIVATE_KEY = "MIIEvgIBADANBgkqhkiG9w0BAQEFAASCBKgwggSkAgEAAoIBAQCfDyVryqv/Z38RZIGg5rL8n3frIfIKDPjZw51kEY8aqlic2rX2sJaakWFK5kxAVNabq16FrOWrdDGOyC42AlMtEfYQnj79iFpevA5poI1jX3LAEiHKDGKWUt1WK74kGdl8uWKQc5+eo9LxLaJq9r8fZod1D/KtYe3G9z2RRAZzHsJkBmM32drfcd3W990MC5JjqQthvC88ZdMEjnvjgNqalXIOK41XMkGJHiTCcjNhixDRMhmkNXgyMMXHjSLxoI8FZ8EMWwidHl45fDTwXO3Zsa5d1TwG8lPe0Ztr8ePdLSuo0IOe0kwEoXDYJurk9POWYAWzBs93HbKZWvvKg5wXAgMBAAECggEAGOG5rN8LgOyjyAi87nqoTTR1AedRgZj95LLhECJfDIDRU9gy1uBQ7uUHHzxfeUDMQZXRN4AQfX2zsu5FrFU4xbglkfvvRqHp4R/x8TwYYg8wWDN97al6UqGr1isJl4QjrYsijA5KTfq6qNfGrIzk4PidAAb6o3zKQXGzw+GsUJ2j/p9R/Pyp+ErC0vwCVNRfM4GC4lRzfA2cE9Px1avQW97CxcGXW6ctjLasHc80jSiX0xFnsrkKQn5HMWBDbrwEO17nQGTXDpvs6snYBZtZu4UpwYyk4NE43a0LqufWh8tcM4cwNmliNpRayyWL7VrtNSPIWoXPzAik2pq/08j0oQKBgQDTpLZBdQC2+4LrIWAAz7Ul9WBqIqQ2oP6n5Uql+kdfZWfKMPTppfPaJwjDxbvf45A2zpSnbvmNZFr+5Z3WpiRnyMe8n6oSy+H7830iNVJw0Vbm6UX/c/Y1HB/ACUEn3LHJDT6u/LBM1PjXGIXtz2AkEq3nb0Qn/AWZQAxGCoFkgwKBgQDAZSLFD+RA1SHpE7ZKr29kviwagiG23xioPVRGVsFFeoTjLoJSp/2/4dQI4NyfS0+HHacQ0aHfh2d2yPpD1HAxcK+IllcUS54uXcypd7xL6x3Rk10I5e9kmzF5TTpWVIlE3s5du5Am8MSiJrMXLmGBtDbTS39Gcsr3m3CcBE8d3QKBgQDKwZR9VxsNMhz1J68yd8qih9YLOA676zasIGWIZyJzSNHLCWXIZV0dVKH38/oN/pPNfdE6Kn3XMBpg8hdpaRedeeOoWAn2Ie7okhcCa7UEMfkgFMEjfrOTo9LjBbqu9qY354Fy4NABe1K9tlewQShoxqBmBNl1uOKgM5TOkQfvAwKBgCdw1DbnshgkWSZJ1zXqTwCtB6eLg9PUWl6q6+rbgBV5L2LPNwIw1BEQ/4GubyvsqWn+hzAoeXG0dV5hhwR+uV05R5LNlx5e/hdtPTaEiEJb+anr9seLM49BTVwbm9j0zYsjzdRjTgLdmsHPAym+ZVjMk+yu7nGHuNoXsHcbXwi1AoGBAJ22IqTPdFnSgmicoidEgHoO8v+8dBewle3SNkQKwIV8P8wIMuKHZ3ND6hDaQHWstbjMJgqZ/2CUPumeIUOZcsdr/CeIyMkQ5wRc8c05OWcxo+iXvbc737E7wB0uFBJB285IAADaIL95DbG9MiM1dAhDqQszYLma4DEefvIcD9Si";
    public static final String PUBLIC_KEY = "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAnw8la8qr/2d/EWSBoOay/J936yHyCgz42cOdZBGPGqpYnNq19rCWmpFhSuZMQFTWm6tehazlq3QxjsguNgJTLRH2EJ4+/YhaXrwOaaCNY19ywBIhygxillLdViu+JBnZfLlikHOfnqPS8S2iava/H2aHdQ/yrWHtxvc9kUQGcx7CZAZjN9na33Hd1vfdDAuSY6kLYbwvPGXTBI5744DampVyDiuNVzJBiR4kwnIzYYsQ0TIZpDV4MjDFx40i8aCPBWfBDFsInR5eOXw08Fzt2bGuXdU8BvJT3tGba/Hj3S0rqNCDntJMBKFw2Cbq5PTzlmAFswbPdx2ymVr7yoOcFwIDAQAB";

    // jwt.service-secret of src/test/resources/config/application.yml: 32 bytes, Base64
    public static final String SERVICE_SECRET = "aQBFYkD7cgBuLIf9U1fMfHUy2tb7hTgH9qgq1MVO9h8=";

    private static final String SERVICE_ROLE = "SERVICE";

    private TestTokens() {
    }

    public static String create(String email, String role) {
        return create(email, role, Duration.ofHours(1));
    }

    public static String create(String email, String role, Duration validity) {
        return SERVICE_ROLE.equals(role)
                ? hmac(SERVICE_SECRET, email, role, validity)
                : Jwts.builder()
                        .subject(email)
                        .claim("role", role)
                        .issuedAt(Date.from(Instant.now()))
                        .expiration(Date.from(Instant.now().plus(validity)))
                        .signWith(privateKey(), Jwts.SIG.RS256)
                        .compact();
    }

    /** RS256 with an RSA key that is not auth-service's: a forged token */
    public static String withAnotherRsaKey(String email, String role) {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return Jwts.builder()
                    .subject(email)
                    .claim("role", role)
                    .expiration(Date.from(Instant.now().plus(Duration.ofHours(1))))
                    .signWith(generator.generateKeyPair().getPrivate(), Jwts.SIG.RS256)
                    .compact();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** HS256 with any Base64 secret, whatever the role: what a holder of that secret could write */
    public static String hmac(String secret, String subject, String role, Duration validity) {
        return Jwts.builder()
                .subject(subject)
                .claim("role", role)
                .issuedAt(Date.from(Instant.now()))
                .expiration(Date.from(Instant.now().plus(validity)))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(secret)), Jwts.SIG.HS256)
                .compact();
    }

    public static PrivateKey privateKey() {
        try {
            return KeyFactory.getInstance("RSA")
                    .generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(PRIVATE_KEY)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
