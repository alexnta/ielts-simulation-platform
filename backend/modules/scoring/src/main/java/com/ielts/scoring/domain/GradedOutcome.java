package com.ielts.scoring.domain;

public enum GradedOutcome {

    CORRECT("Correct"),
    INCORRECT("Incorrect"),
    UNANSWERED("Unanswered"),

    /** Not gradable here: an essay, waiting for a person. */
    PENDING_MANUAL("PendingManual");

    private final String displayName;

    GradedOutcome(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }
}
