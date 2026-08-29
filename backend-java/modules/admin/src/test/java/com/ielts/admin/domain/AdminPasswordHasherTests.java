package com.ielts.admin.domain;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AdminPasswordHasherTests {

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
        assertTrue(AdminPasswordHasher.verify(HASH_FROM_DOTNET, PASSWORD_FOR_DOTNET_HASH));
    }

    @Test
    @DisplayName("rejects the wrong password against a .NET hash")
    void rejectsWrongPasswordAgainstDotNetHash() {
        assertFalse(AdminPasswordHasher.verify(HASH_FROM_DOTNET, "local-admin-passwordx"));
        assertFalse(AdminPasswordHasher.verify(HASH_FROM_DOTNET, "Local-Admin-Password"));
    }

    @Test
    @DisplayName("round-trips its own hashes")
    void roundTripsOwnHash() {
        String hash = AdminPasswordHasher.hash("a-perfectly-fine-password");
        assertTrue(AdminPasswordHasher.verify(hash, "a-perfectly-fine-password"));
        assertFalse(AdminPasswordHasher.verify(hash, "a-perfectly-fine-passwore"));
    }

    @Test
    @DisplayName("salts every hash, so the same password hashes differently")
    void saltsEveryHash() {
        assertNotEquals(AdminPasswordHasher.hash("same-password-here"), AdminPasswordHasher.hash("same-password-here"));
    }

    @Test
    @DisplayName("writes the v1.iterations.salt.hash format")
    void writesExpectedFormat() {
        String[] parts = AdminPasswordHasher.hash("another-password-x").split("\\.");
        org.junit.jupiter.api.Assertions.assertEquals(4, parts.length);
        org.junit.jupiter.api.Assertions.assertEquals("v1", parts[0]);
        org.junit.jupiter.api.Assertions.assertEquals("100000", parts[1]);
    }

    @Test
    @DisplayName("rejects malformed stored hashes instead of throwing")
    void rejectsMalformedHashes() {
        assertFalse(AdminPasswordHasher.verify(null, "password-1234"));
        assertFalse(AdminPasswordHasher.verify("", "password-1234"));
        assertFalse(AdminPasswordHasher.verify("v2.100000.aaaa.bbbb", "password-1234"));
        assertFalse(AdminPasswordHasher.verify("v1.notanumber.aaaa.bbbb", "password-1234"));
        assertFalse(AdminPasswordHasher.verify("v1.0.aaaa.bbbb", "password-1234"));
        assertFalse(AdminPasswordHasher.verify("v1.100000.!!!notbase64!!!.bbbb", "password-1234"));
        assertFalse(AdminPasswordHasher.verify("v1.100000.aaaa", "password-1234"));
    }
}
