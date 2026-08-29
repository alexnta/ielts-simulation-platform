package com.ielts.contracts;

/**
 * The event names on the wire. They are persisted in outbox rows and matched by
 * consumers on exact text, so they are not renamed casually.
 */
public final class IntegrationEventTypes {

    public static final String ATTEMPT_SUBMITTED = "AttemptSubmitted";
    public static final String ATTEMPT_GRADED = "AttemptGraded";
    public static final String WRITING_MARKED = "WritingMarked";

    private IntegrationEventTypes() {
    }
}
