package com.ielts.catalog.domain;

public enum ExamSectionType {

    LISTENING("Listening"),
    READING("Reading"),
    WRITING("Writing");

    private final String displayName;

    ExamSectionType(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }

    public static ExamSectionType fromDisplayName(String value) {
        for (ExamSectionType type : values()) {
            if (type.displayName.equals(value)) {
                return type;
            }
        }
        throw new IllegalArgumentException("Unknown section type: " + value);
    }
}
