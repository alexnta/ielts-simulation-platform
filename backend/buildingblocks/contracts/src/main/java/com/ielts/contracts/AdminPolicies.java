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

    /**
     * Runs classes: creates them, assigns papers to them, and sees the results
     * of the students in them — their students, not everybody's. Deliberately
     * not a rename of Admin: somebody still has to create these accounts and
     * publish the material shared between classes.
     */
    public static final String TEACHER = "Teacher";

    private AdminPolicies() {
    }
}
