package com.ielts.contracts;

public enum IntegrationEventConsumptionResult {

    /** Done with; the outbox row is marked processed. */
    HANDLED,

    /** Not now; the row keeps its place and is tried again after a backoff. */
    RETRY
}
