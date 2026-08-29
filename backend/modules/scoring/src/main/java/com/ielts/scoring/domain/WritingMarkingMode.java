package com.ielts.scoring.domain;

/**
 * How a marker recorded a Writing band: through the four official IELTS criteria
 * with the overall band derived, or as a single overall band.
 */
public enum WritingMarkingMode {

    CRITERIA("Criteria"),
    OVERALL("Overall");

    private final String displayName;

    WritingMarkingMode(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }

    public static WritingMarkingMode fromDisplayName(String value) {
        for (WritingMarkingMode mode : values()) {
            if (mode.displayName.equals(value)) {
                return mode;
            }
        }
        throw new IllegalArgumentException("Unknown writing marking mode: " + value);
    }
}
