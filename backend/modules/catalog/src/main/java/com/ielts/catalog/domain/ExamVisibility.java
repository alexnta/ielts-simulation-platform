package com.ielts.catalog.domain;

public enum ExamVisibility {

    PUBLIC("Public"),
    CLASS("Class");

    private final String displayName;

    ExamVisibility(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }

    public static ExamVisibility fromDisplayName(String value) {
        for (ExamVisibility visibility : values()) {
            if (visibility.displayName.equals(value)) {
                return visibility;
            }
        }
        throw new IllegalArgumentException("Unknown exam visibility: " + value);
    }
}
