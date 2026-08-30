package com.ielts.security;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PasswordHasherTests {

    /**
     * Written by the .NET host's PBKDF2 implementation for the seed account, taken
     * from a live database. If Java ever derives a different key from the same
     * salt and iteration count, every existing admin loses their password, so this
     * pins the two implementations together.
     */
    private static final String HASH_FROM_DOTNET =
            "v1.100000.nx3jneEBdk4L4Uv7VvsL0A==.jJph9gvGgiaOSUppKy95LTwkfJZ5hUfkDZLItkNXB54=";
    private static final String PASSWORD_FOR_DOTNET_HASH = "local-admin-password";

    @Test
    @DisplayName("verifies a hash written by the .NET host")
    void verifiesDotNetHash() {
        assertTrue(PasswordHasher.verify(HASH_FROM_DOTNET, PASSWORD_FOR_DOTNET_HASH));
    }

    @Test
    @DisplayName("rejects the wrong password against a .NET hash")
    void rejectsWrongPasswordAgainstDotNetHash() {
        assertFalse(PasswordHasher.verify(HASH_FROM_DOTNET, "local-admin-passwordx"));
        assertFalse(PasswordHasher.verify(HASH_FROM_DOTNET, "Local-Admin-Password"));
    }

    @Test
    @DisplayName("round-trips its own hashes")
    void roundTripsOwnHash() {
        String hash = PasswordHasher.hash("a-perfectly-fine-password");
        assertTrue(PasswordHasher.verify(hash, "a-perfectly-fine-password"));
        assertFalse(PasswordHasher.verify(hash, "a-perfectly-fine-passwore"));
    }

    @Test
    @DisplayName("salts every hash, so the same password hashes differently")
    void saltsEveryHash() {
        assertNotEquals(PasswordHasher.hash("same-password-here"), PasswordHasher.hash("same-password-here"));
    }

    @Test
    @DisplayName("writes the v1.iterations.salt.hash format")
    void writesExpectedFormat() {
        String[] parts = PasswordHasher.hash("another-password-x").split("\\.");
        org.junit.jupiter.api.Assertions.assertEquals(4, parts.length);
        org.junit.jupiter.api.Assertions.assertEquals("v1", parts[0]);
        org.junit.jupiter.api.Assertions.assertEquals("600000", parts[1]);
    }

    @Test
    @DisplayName("still verifies the old cost, and asks for it to be replaced")
    void marksTheOldCostForRehash() {
        // The .NET-era hash opens the account and is then upgraded on the way past.
        assertTrue(PasswordHasher.verify(HASH_FROM_DOTNET, PASSWORD_FOR_DOTNET_HASH));
        assertTrue(PasswordHasher.needsRehash(HASH_FROM_DOTNET));
    }

    @Test
    @DisplayName("does not ask for a rehash of what it just wrote")
    void leavesCurrentHashesAlone() {
        assertFalse(PasswordHasher.needsRehash(PasswordHasher.hash("a-current-password")));
    }

    @Test
    @DisplayName("treats a hash it cannot read as one to replace")
    void marksUnreadableHashesForRehash() {
        assertTrue(PasswordHasher.needsRehash("v2.600000.aaaa.bbbb"));
        assertTrue(PasswordHasher.needsRehash("v1.notanumber.aaaa.bbbb"));
        assertTrue(PasswordHasher.needsRehash("$argon2id$v=19$m=65536,t=3,p=4$c2FsdA$aGFzaA"));
        // Nothing to replace: an account with no password signs in through Google.
        assertFalse(PasswordHasher.needsRehash(null));
        assertFalse(PasswordHasher.needsRehash(""));
    }

    @Test
    @DisplayName("rejects malformed stored hashes instead of throwing")
    void rejectsMalformedHashes() {
        assertFalse(PasswordHasher.verify(null, "password-1234"));
        assertFalse(PasswordHasher.verify("", "password-1234"));
        assertFalse(PasswordHasher.verify("v2.100000.aaaa.bbbb", "password-1234"));
        assertFalse(PasswordHasher.verify("v1.notanumber.aaaa.bbbb", "password-1234"));
        assertFalse(PasswordHasher.verify("v1.0.aaaa.bbbb", "password-1234"));
        assertFalse(PasswordHasher.verify("v1.100000.!!!notbase64!!!.bbbb", "password-1234"));
        assertFalse(PasswordHasher.verify("v1.100000.aaaa", "password-1234"));
    }
}
