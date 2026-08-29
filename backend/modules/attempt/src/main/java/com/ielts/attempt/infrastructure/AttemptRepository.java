package com.ielts.attempt.infrastructure;

import com.ielts.attempt.domain.Attempt;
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
}
