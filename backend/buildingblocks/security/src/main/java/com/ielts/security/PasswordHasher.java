package com.ielts.security;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.spec.InvalidKeySpecException;
import java.util.Base64;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * PBKDF2-SHA256 password hashing. Hash format:
 * v1.{iterations}.{base64Salt}.{base64Hash}. Verification is constant time.
 *
 * <p>The format is byte-compatible with the .NET host this platform was ported
 * from, so hashes already in the database still verify. Shared by every module
 * that owns accounts, so staff and candidates are protected the same way.
 */
public final class PasswordHasher {

    private static final int SALT_SIZE_BYTES = 16;
    private static final int KEY_SIZE_BYTES = 32;
    private static final int DEFAULT_ITERATIONS = 100_000;
    private static final String VERSION_PREFIX = "v1";
    private static final String ALGORITHM = "PBKDF2WithHmacSHA256";

    private static final SecureRandom RANDOM = new SecureRandom();

    private PasswordHasher() {
    }

    public static String hash(String password) {
        return hash(password, DEFAULT_ITERATIONS);
    }

    public static String hash(String password, int iterations) {
        if (password == null || password.isEmpty()) {
            throw new IllegalArgumentException("password must not be null or empty");
        }

        byte[] salt = new byte[SALT_SIZE_BYTES];
        RANDOM.nextBytes(salt);
        byte[] key = deriveKey(password, salt, iterations, KEY_SIZE_BYTES);

        Base64.Encoder encoder = Base64.getEncoder();
        return VERSION_PREFIX + "." + iterations + "." + encoder.encodeToString(salt) + "." + encoder.encodeToString(key);
    }

    public static boolean verify(String storedHash, String password) {
        if (storedHash == null || storedHash.isBlank() || password == null || password.isEmpty()) {
            return false;
        }

        String[] parts = storedHash.split("\\.");
        if (parts.length != 4 || !VERSION_PREFIX.equals(parts[0])) {
            return false;
        }

        int iterations;
        try {
            iterations = Integer.parseInt(parts[1]);
        } catch (NumberFormatException ex) {
            return false;
        }
        if (iterations <= 0) {
            return false;
        }

        byte[] salt;
        byte[] expectedKey;
        try {
            Base64.Decoder decoder = Base64.getDecoder();
            salt = decoder.decode(parts[2]);
            expectedKey = decoder.decode(parts[3]);
        } catch (IllegalArgumentException ex) {
            return false;
        }

        byte[] actualKey = deriveKey(password, salt, iterations, expectedKey.length);
        return MessageDigest.isEqual(actualKey, expectedKey);
    }

    private static byte[] deriveKey(String password, byte[] salt, int iterations, int keyLengthBytes) {
        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, iterations, keyLengthBytes * 8);
        try {
            return SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).getEncoded();
        } catch (NoSuchAlgorithmException | InvalidKeySpecException ex) {
            throw new IllegalStateException("PBKDF2-SHA256 is not available", ex);
        } finally {
            spec.clearPassword();
        }
    }
}
