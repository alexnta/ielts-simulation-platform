package com.ielts.attempt.infrastructure;

import com.ielts.attempt.domain.Attempt;
import com.ielts.contracts.CandidateAttemptDirectory;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Attempt answering, for a class register, what a set of students has sat of a
 * set of papers.
 *
 * <p>It returns the sitting and nothing about the paper's content or its marks:
 * ids, which section, what state it is in, and when it was handed in. What it
 * came to is Report's to answer, and a register asks both rather than either
 * module holding the other's data.
 */
@Service
public class CandidateAttemptDirectoryService implements CandidateAttemptDirectory {

    private final AttemptRepository attempts;

    public CandidateAttemptDirectoryService(AttemptRepository attempts) {
        this.attempts = attempts;
    }

    @Override
    @Transactional(readOnly = true)
    public List<SatAttempt> attemptsOf(Collection<UUID> candidateIds, Collection<UUID> examVersionIds) {
        // Neither side may be empty: "in ()" is not a query, and a caller with an
        // empty roster must get nothing rather than everything.
        if (candidateIds == null || candidateIds.isEmpty()
                || examVersionIds == null || examVersionIds.isEmpty()) {
            return List.of();
        }

        List<Attempt> found = attempts.findByCandidateIdInAndExamVersionIdIn(candidateIds, examVersionIds);
        return found.stream()
                .map(attempt -> new SatAttempt(
                        attempt.getId(),
                        attempt.getCandidateId(),
                        attempt.getExamVersionId(),
                        attempt.getSectionType(),
                        attempt.getStatus().displayName(),
                        attempt.getSubmittedAtUtc()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Set<UUID> attemptIdsOf(Collection<UUID> candidateIds) {
        if (candidateIds == null || candidateIds.isEmpty()) {
            return Set.of();
        }
        return attempts.findByCandidateIdIn(candidateIds).stream()
                .map(Attempt::getId)
                .collect(Collectors.toSet());
    }
}
