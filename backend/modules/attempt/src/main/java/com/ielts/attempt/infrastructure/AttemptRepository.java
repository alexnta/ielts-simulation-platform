package com.ielts.attempt.infrastructure;

import com.ielts.attempt.domain.Attempt;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AttemptRepository extends JpaRepository<Attempt, UUID> {

    /**
     * Takes the row lock before reading. Two tabs of the same attempt, or a submit
     * racing the buffer flush, would otherwise interleave and lose an answer the
     * server had already accepted.
     */
    @Query(value = "SELECT * FROM attempt.attempts WHERE id = :id FOR UPDATE", nativeQuery = true)
    Optional<Attempt> findByIdForUpdate(@Param("id") UUID id);

    List<Attempt> findByCandidateIdOrderByCreatedAtDesc(UUID candidateId);

    /**
     * What these candidates have sat, of these papers. Drives a class register,
     * which asks the question from the other end than a marking queue does:
     * these people and these versions, rather than this submission and whose it
     * is.
     */
    List<Attempt> findByCandidateIdInAndExamVersionIdIn(
            Collection<UUID> candidateIds, Collection<UUID> examVersionIds);

    /** Every attempt these candidates sat, for a caller narrowing a query to them. */
    List<Attempt> findByCandidateIdIn(Collection<UUID> candidateIds);

    /**
     * Attempts whose deadline has passed but which have no submission yet, so
     * running out of time still produces a marked paper. Both live statuses are
     * looked at: a request that arrived late already flipped some of these to
     * Expired without sealing anything, and an abandoned attempt is still
     * InProgress because nobody has asked about it since.
     *
     * <p>Returns ids rather than rows: each is then re-read under its own row
     * lock, so a sweep cannot race a candidate submitting at the last second.
     */
    @Query(value = """
            SELECT id FROM attempt.attempts
            WHERE submission_json IS NULL
              AND target_end_at_utc IS NOT NULL
              AND target_end_at_utc <= :deadline
              AND status IN ('InProgress', 'Expired')
            ORDER BY target_end_at_utc
            LIMIT :limit
            """, nativeQuery = true)
    List<UUID> findSealableExpiredIds(@Param("deadline") OffsetDateTime deadline, @Param("limit") int limit);
}
