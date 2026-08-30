package com.ielts.contracts;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * What a set of candidates has sat, of a set of papers.
 *
 * <p>Owned by Attempt. {@link AttemptCandidateDirectory} answers the opposite
 * direction — this attempt, whose is it — which is what a marking queue needs
 * because it starts from submissions. A class results screen starts from people
 * and papers instead: these thirty students, these four assigned versions, what
 * happened. Asking that through the existing contract would mean listing every
 * attempt in the database and discarding almost all of it.
 */
public interface CandidateAttemptDirectory {

    /** One sitting, as a register shows it. No answers and no marks. */
    record SatAttempt(
            UUID attemptId,
            UUID candidateId,
            UUID examVersionId,
            String sectionType,
            String status,
            OffsetDateTime submittedAtUtc) {
    }

    /**
     * Every attempt by one of {@code candidateIds} against one of
     * {@code examVersionIds}, including those still in progress: a teacher
     * looking at a register wants to see who started and did not finish.
     *
     * <p>An empty collection on either side returns nothing rather than
     * everything, because "no students yet" must not read as "all students".
     */
    List<SatAttempt> attemptsOf(Collection<UUID> candidateIds, Collection<UUID> examVersionIds);

    /**
     * Just the attempt ids these candidates sat, of any paper.
     *
     * <p>For a caller that needs to narrow a query it is about to run rather
     * than describe what was sat: the marking queue starts from submissions,
     * which carry an attempt id and no candidate, so without this it can only
     * load every submission in the deployment and throw most of them away.
     *
     * <p>An empty input returns an empty set, not everything.
     */
    Set<UUID> attemptIdsOf(Collection<UUID> candidateIds);
}
