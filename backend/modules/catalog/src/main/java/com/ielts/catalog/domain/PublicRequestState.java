package com.ielts.catalog.domain;

public enum PublicRequestState {

    NOT_REQUESTED("NotRequested"),
    PENDING("Pending"),
    APPROVED("Approved"),
    REJECTED("Rejected");

    private final String displayName;

    PublicRequestState(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }

    public static PublicRequestState fromDisplayName(String value) {
        for (PublicRequestState state : values()) {
            if (state.displayName.equals(value)) {
                return state;
            }
        }
        throw new IllegalArgumentException("Unknown public request state: " + value);
    }
}
