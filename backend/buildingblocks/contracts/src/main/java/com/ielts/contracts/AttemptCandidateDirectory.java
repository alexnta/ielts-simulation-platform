package com.ielts.contracts;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * Which candidate sat an attempt, for modules that hold an attempt id and
 * nothing else.
 *
 * <p>Owned by Attempt, which is the only module that knows whose an attempt is.
 * Scoring consumes it so a marker can see whose paper is in front of them
 * without Scoring keeping a second copy of the answer that could drift from
 * {@link AttemptAccessPolicy}.
 *
 * <p>The lookup is by batch because its caller is a queue screen: resolving one
 * attempt at a time would turn a page of fifty papers into fifty round trips.
 */
public interface AttemptCandidateDirectory {

    /**
     * Maps each known attempt to the candidate who sat it.
     *
     * <p>An attempt is absent from the result when it does not exist, and also
     * when nobody signed in to sit it — a walk-in sitting belongs to no
     * candidate, which is not the same as an id that is wrong. Callers must
     * treat both as "no name to show" rather than as an error.
     */
    Map<UUID, UUID> candidateIdsByAttempt(Collection<UUID> attemptIds);
}
