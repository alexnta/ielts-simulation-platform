package com.ielts.catalog.domain;

/** Stored as its name, matching the string the .NET host writes. */
public enum ExamType {

    ACADEMIC("Academic");

    private final String displayName;

    ExamType(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }

    public static ExamType fromDisplayName(String value) {
        for (ExamType type : values()) {
            if (type.displayName.equals(value)) {
                return type;
            }
        }
        throw new IllegalArgumentException("Unknown exam type: " + value);
    }
}
