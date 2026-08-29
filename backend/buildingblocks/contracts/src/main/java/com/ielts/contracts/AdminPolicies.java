package com.ielts.contracts;

/**
 * Authorisation names shared across modules. They live here so a module can
 * guard its own endpoints without depending on the Admin module.
 */
public final class AdminPolicies {

    /** Grants full admin access including user management and publishing. */
    public static final String ADMIN = "Admin";

    /** Grants catalog editing (import, answer keys) to Admin and Editor roles. */
    public static final String EDITOR = "Editor";

    private AdminPolicies() {
    }
}
