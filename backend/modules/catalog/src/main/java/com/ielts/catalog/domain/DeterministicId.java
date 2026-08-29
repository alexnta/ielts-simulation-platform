package com.ielts.catalog.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.UUID;

/**
 * Derives an id from a name, so importing the same source twice yields the same
 * ids and an import is repeatable rather than producing a fresh graph each time.
 *
 * <p>The layout is .NET's, not Java's, and the difference is not cosmetic. .NET
 * lays a Guid's first three fields out little-endian in a byte array and reads
 * them back the same way, a leftover of the Windows GUID struct; Java treats the
 * sixteen bytes as big-endian throughout. Reading or writing those bytes the
 * Java way would give different ids for the same names, so re-importing existing
 * content would create a second copy instead of matching the first.
 */
public final class DeterministicId {

    private static final UUID IMPORT_NAMESPACE = UUID.fromString("bcedf690-b3bb-437f-a8df-ea6889a34f0d");

    private DeterministicId() {
    }

    public static UUID forName(String name) {
        byte[] namespaceBytes = toDotNetBytes(IMPORT_NAMESPACE);
        byte[] nameBytes = name.getBytes(StandardCharsets.UTF_8);
        byte[] input = new byte[namespaceBytes.length + nameBytes.length];
        System.arraycopy(namespaceBytes, 0, input, 0, namespaceBytes.length);
        System.arraycopy(nameBytes, 0, input, namespaceBytes.length, nameBytes.length);

        return fromDotNetBytes(sha256(input));
    }

    /** The byte order .NET's {@code Guid.ToByteArray} produces. */
    static byte[] toDotNetBytes(UUID uuid) {
        long high = uuid.getMostSignificantBits();
        long low = uuid.getLeastSignificantBits();
        byte[] bytes = new byte[16];

        int first = (int) (high >> 32);
        bytes[0] = (byte) first;
        bytes[1] = (byte) (first >> 8);
        bytes[2] = (byte) (first >> 16);
        bytes[3] = (byte) (first >> 24);

        short second = (short) (high >> 16);
        bytes[4] = (byte) second;
        bytes[5] = (byte) (second >> 8);

        short third = (short) high;
        bytes[6] = (byte) third;
        bytes[7] = (byte) (third >> 8);

        for (int index = 0; index < 8; index++) {
            bytes[8 + index] = (byte) (low >> (56 - 8 * index));
        }

        return bytes;
    }

    /** The way .NET's {@code new Guid(byte[])} reads sixteen bytes back. */
    static UUID fromDotNetBytes(byte[] bytes) {
        long first = ((long) (bytes[0] & 0xFF))
                | ((long) (bytes[1] & 0xFF) << 8)
                | ((long) (bytes[2] & 0xFF) << 16)
                | ((long) (bytes[3] & 0xFF) << 24);
        long second = (bytes[4] & 0xFFL) | ((bytes[5] & 0xFFL) << 8);
        long third = (bytes[6] & 0xFFL) | ((bytes[7] & 0xFFL) << 8);
        long high = (first << 32) | (second << 16) | third;

        long low = 0;
        for (int index = 8; index < 16; index++) {
            low = (low << 8) | (bytes[index] & 0xFFL);
        }

        return new UUID(high, low);
    }

    private static byte[] sha256(byte[] input) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(input);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available", ex);
        }
    }
}
