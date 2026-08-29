package com.ielts.scoring.domain;

public enum WritingMarkingStatus {

    PENDING_REVIEW("PendingReview"),
    MARKED("Marked");

    private final String displayName;

    WritingMarkingStatus(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }

    public static WritingMarkingStatus fromDisplayName(String value) {
        for (WritingMarkingStatus status : values()) {
            if (status.displayName.equals(value)) {
                return status;
            }
        }
        throw new IllegalArgumentException("Unknown writing marking status: " + value);
    }

    /** Case-insensitive, for a status supplied as a query parameter. */
    public static WritingMarkingStatus parseOrNull(String value) {
        if (value == null) {
            return null;
        }
        for (WritingMarkingStatus status : values()) {
            if (status.displayName.equalsIgnoreCase(value.trim())) {
                return status;
            }
        }
        return null;
    }
}
