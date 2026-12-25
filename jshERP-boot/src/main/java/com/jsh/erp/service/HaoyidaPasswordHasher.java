package com.jsh.erp.service;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import org.springframework.stereotype.Service;

/**
 * Staged password-storage upgrade helper (not wired into login yet).
 *
 * The native frontend sends a 32-char MD5 digest as the password credential.
 * New hashes wrap that client digest with PBKDF2-HMAC-SHA256 and a random salt,
 * while matches() still accepts historical MD5 values for a later dual-read
 * migration. This only improves server-side storage; it does not replace TLS.
 */
@Service
public class HaoyidaPasswordHasher {

    public static final String PREFIX = "pbkdf2-sha256$";
    public static final int DEFAULT_ITERATIONS = 120000;
    private static final int SALT_BYTES = 16;
    private static final int KEY_BITS = 256;

    public String hash(String clientDigest) {
        return hash(clientDigest, DEFAULT_ITERATIONS);
    }

    public String hash(String clientDigest, int iterations) {
        if (clientDigest == null || clientDigest.isEmpty()) {
            throw new IllegalArgumentException("password credential must not be empty");
        }
        if (iterations < 10000) {
            throw new IllegalArgumentException("iterations too low");
        }
        byte[] salt = new byte[SALT_BYTES];
        new SecureRandom().nextBytes(salt);
        byte[] derived = derive(clientDigest, salt, iterations);
        Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();
        return PREFIX + iterations + "$" + encoder.encodeToString(salt) + "$" + encoder.encodeToString(derived);
    }

    public boolean matches(String candidate, String stored) {
        if (candidate == null || stored == null) {
            return false;
        }
        if (!stored.startsWith(PREFIX)) {
            return stored.equalsIgnoreCase(candidate);
        }
        try {
            String[] parts = stored.split("\\$", -1);
            if (parts.length != 4 || !"pbkdf2-sha256".equals(parts[0])) {
                return false;
            }
            int iterations = Integer.parseInt(parts[1]);
            if (iterations < 10000 || iterations > 2000000) {
                return false;
            }
            Base64.Decoder decoder = Base64.getUrlDecoder();
            byte[] salt = decoder.decode(parts[2]);
            byte[] expected = decoder.decode(parts[3]);
            byte[] actual = derive(candidate, salt, iterations);
            return MessageDigest.isEqual(expected, actual);
        } catch (RuntimeException e) {
            return false;
        }
    }

    public boolean isLegacyMd5(String stored) {
        return stored != null && stored.matches("[0-9a-fA-F]{32}");
    }

    public boolean needsUpgrade(String stored) {
        return stored != null && !stored.startsWith(PREFIX);
    }

    private byte[] derive(String clientDigest, byte[] salt, int iterations) {
        PBEKeySpec spec = new PBEKeySpec(clientDigest.toCharArray(), salt, iterations, KEY_BITS);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (Exception e) {
            throw new IllegalStateException("PBKDF2WithHmacSHA256 unavailable", e);
        } finally {
            spec.clearPassword();
        }
    }
}
