package com.monssef.productservice.auth;

import io.jsonwebtoken.security.Keys;

import javax.crypto.SecretKey;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/**
 * Reads the keys of the environment variables. A key that cannot be read, or too short, stops the service at
 * startup with a message saying which variable is wrong.
 */
final class JwtKeys {

    private static final int MIN_RSA_BITS = 2048;
    private static final int MIN_SECRET_BYTES = 32; // 256 bits: the minimum for HS256

    private JwtKeys() {
    }

    /**
     * Public key of auth-service, X.509: one line of Base64 (the DER bytes,
     * {@code openssl pkey -in jwt.pem -pubout -outform DER | base64 -w0}) or a PEM with its BEGIN / END lines.
     */
    static RSAPublicKey publicKey(String text, String variable) {
        try {
            var key = (RSAPublicKey) KeyFactory.getInstance("RSA")
                    .generatePublic(new X509EncodedKeySpec(base64(text, variable)));
            int bits = key.getModulus().bitLength();
            if (bits < MIN_RSA_BITS) {
                throw new IllegalArgumentException(
                        variable + " is a " + bits + "-bit RSA key: " + MIN_RSA_BITS + " bits at least");
            }
            return key;
        } catch (GeneralSecurityException | ClassCastException e) {
            throw new IllegalArgumentException(variable + " is not an RSA public key in X.509 format", e);
        }
    }

    /** HMAC key of the SERVICE tokens, Base64, 256 bits at least ({@code openssl rand -base64 32}) */
    static SecretKey serviceKey(String text, String variable) {
        byte[] bytes = base64(text, variable);
        if (bytes.length < MIN_SECRET_BYTES) {
            throw new IllegalArgumentException(
                    variable + " is " + bytes.length * 8 + " bits: 256 bits at least (openssl rand -base64 32)");
        }
        return Keys.hmacShaKeyFor(bytes);
    }

    private static byte[] base64(String text, String variable) {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException(variable + " is empty");
        }
        String base64 = text.replaceAll("-----[A-Z ]+-----", "").replaceAll("\\s", "");
        try {
            return Base64.getDecoder().decode(base64);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(variable + " is not Base64", e);
        }
    }
}
