package com.ielts.catalog.domain;

public enum ExamSectionType {

    LISTENING("Listening"),
    READING("Reading"),
    /**
     * Speaking is practice only: there is no recording and no mark. A section
     * holds the prompts an examiner would put, so a candidate can rehearse
     * against the real thing and the real clock.
     */
    SPEAKING("Speaking"),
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
