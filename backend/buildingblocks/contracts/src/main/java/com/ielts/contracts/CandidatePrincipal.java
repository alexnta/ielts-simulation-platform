package com.ielts.contracts;

import java.util.UUID;

/**
 * Who is sitting the test. Separate from {@link AdminPrincipal} on purpose: a
 * module that means to check for staff cannot accidentally accept a candidate.
 */
public record CandidatePrincipal(UUID candidateId, String email, String displayName) {

    /** The authority a candidate token carries. */
    public static final String ROLE = "Candidate";

    @Override
    public String toString() {
        return candidateId.toString();
    }
}
