package com.monssef.authservice.auth;

import java.math.BigInteger;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.interfaces.RSAKey;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.util.Base64;

/**
 * Reads the RSA key of an environment variable: one line of Base64 (the DER bytes), or a PEM file with its
 * "-----BEGIN ...-----" lines, whose body is the same Base64. A key that cannot be read, or shorter than
 * 2048 bits, stops the service at startup with a message saying which variable is wrong.
 */
final class RsaKeys {

    private static final int MIN_BITS = 2048;

    private RsaKeys() {
    }

    /** PKCS#8 private key: {@code openssl pkcs8 -topk8 -nocrypt -in jwt.pem -outform DER | base64 -w0} */
    static RSAPrivateCrtKey privateKey(String text, String variable) {
        try {
            var key = KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(der(text, variable)));
            if (!(key instanceof RSAPrivateCrtKey crtKey)) {
                throw new IllegalArgumentException(variable + " must be a complete RSA private key (PKCS#8)");
            }
            return checkSize(crtKey, variable);
        } catch (GeneralSecurityException e) {
            throw new IllegalArgumentException(variable + " is not an RSA private key in PKCS#8 format", e);
        }
    }

    /** The public half of a private key, to check the tokens this service signed itself */
    static RSAPublicKey publicKeyOf(RSAPrivateCrtKey privateKey) {
        try {
            BigInteger modulus = privateKey.getModulus();
            return (RSAPublicKey) KeyFactory.getInstance("RSA")
                    .generatePublic(new RSAPublicKeySpec(modulus, privateKey.getPublicExponent()));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Cannot derive the public key", e);
        }
    }

    private static byte[] der(String text, String variable) {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException(variable + " is empty");
        }
        String base64 = text.replaceAll("-----[A-Z ]+-----", "").replaceAll("\\s", "");
        try {
            return Base64.getDecoder().decode(base64);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(variable + " is neither Base64 nor PEM", e);
        }
    }

    private static <K extends RSAKey> K checkSize(K key, String variable) {
        int bits = key.getModulus().bitLength();
        if (bits < MIN_BITS) {
            throw new IllegalArgumentException(
                    variable + " is a " + bits + "-bit RSA key: " + MIN_BITS + " bits at least");
        }
        return key;
    }
}
