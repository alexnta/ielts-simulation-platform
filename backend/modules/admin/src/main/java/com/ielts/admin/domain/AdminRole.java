package com.ielts.admin.domain;

import java.util.Locale;
import java.util.Optional;

/**
 * Persisted as the integer the .NET enum used, so the value in the column keeps
 * its meaning across the port: Admin = 1, Editor = 2.
 */
public enum AdminRole {

    ADMIN(1, "Admin"),
    EDITOR(2, "Editor");

    private final int dbValue;
    private final String displayName;

    AdminRole(int dbValue, String displayName) {
        this.dbValue = dbValue;
        this.displayName = displayName;
    }

    public int dbValue() {
        return dbValue;
    }

    /** The name the API speaks: "Admin" or "Editor". */
    public String displayName() {
        return displayName;
    }

    public static AdminRole fromDbValue(int value) {
        for (AdminRole role : values()) {
            if (role.dbValue == value) {
                return role;
            }
        }
        throw new IllegalArgumentException("Unknown admin role value: " + value);
    }

    /** Case-insensitive, matching the .NET parser. Unknown input is rejected. */
    public static Optional<AdminRole> tryParse(String value) {
        if (value == null) {
            return Optional.empty();
        }
        return switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "admin" -> Optional.of(ADMIN);
            case "editor" -> Optional.of(EDITOR);
            default -> Optional.empty();
        };
    }
}
