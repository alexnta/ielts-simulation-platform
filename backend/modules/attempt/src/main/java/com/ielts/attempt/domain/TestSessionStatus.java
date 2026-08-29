package com.ielts.attempt.domain;

public enum TestSessionStatus {

    IN_PROGRESS("InProgress"),
    COMPLETED("Completed");

    private final String displayName;

    TestSessionStatus(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }

    public static TestSessionStatus fromDisplayName(String value) {
        for (TestSessionStatus status : values()) {
            if (status.displayName.equals(value)) {
                return status;
            }
        }
        throw new IllegalArgumentException("Unknown test session status: " + value);
    }
}
