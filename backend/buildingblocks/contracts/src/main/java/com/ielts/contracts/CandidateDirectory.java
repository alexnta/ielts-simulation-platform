package com.ielts.contracts;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * Who a candidate is, for modules that hold a candidate id and need to show a
 * person rather than a UUID.
 *
 * <p>Owned by Candidate. This is deliberately the smallest identity a marker
 * needs — a name to recognise and an email to tell two identical names apart.
 * It carries no password state, no token version and no login history, so
 * consuming it can never widen into an authentication path.
 */
public interface CandidateDirectory {

    /** The part of a candidate a marker is allowed to see. */
    record CandidateSummary(UUID candidateId, String displayName, String email) {
    }

    /** Unknown ids are absent from the result rather than mapped to a blank. */
    Map<UUID, CandidateSummary> candidatesById(Collection<UUID> candidateIds);
}
