package com.ielts.catalog.domain;

public enum ExamVersionStatus {

    DRAFT("Draft"),
    PUBLISHED("Published");

    private final String displayName;

    ExamVersionStatus(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }

    public static ExamVersionStatus fromDisplayName(String value) {
        for (ExamVersionStatus status : values()) {
            if (status.displayName.equals(value)) {
                return status;
            }
        }
        throw new IllegalArgumentException("Unknown exam version status: " + value);
    }
}
