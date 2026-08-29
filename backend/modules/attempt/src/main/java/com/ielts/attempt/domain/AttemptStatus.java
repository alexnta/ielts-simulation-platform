package com.ielts.attempt.domain;

public enum AttemptStatus {

    CREATED("Created"),
    IN_PROGRESS("InProgress"),
    SUBMITTED("Submitted"),
    EXPIRED("Expired");

    private final String displayName;

    AttemptStatus(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }

    public static AttemptStatus fromDisplayName(String value) {
        for (AttemptStatus status : values()) {
            if (status.displayName.equals(value)) {
                return status;
            }
        }
        throw new IllegalArgumentException("Unknown attempt status: " + value);
    }
}
