package com.ielts.attempt.infrastructure;

import com.ielts.attempt.domain.Attempt;
import com.ielts.contracts.AttemptCandidateDirectory;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Attempt answering, for other modules, which candidate a paper belongs to. */
@Service
public class AttemptCandidateDirectoryService implements AttemptCandidateDirectory {

    private final AttemptRepository attempts;

    public AttemptCandidateDirectoryService(AttemptRepository attempts) {
        this.attempts = attempts;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, UUID> candidateIdsByAttempt(Collection<UUID> attemptIds) {
        if (attemptIds == null || attemptIds.isEmpty()) {
            return Map.of();
        }

        Map<UUID, UUID> byAttempt = new HashMap<>();
        for (Attempt attempt : attempts.findAllById(attemptIds)) {
            // An attempt nobody signed in for is left out: it belongs to no
            // candidate, and mapping it to null would make an anonymous sitting
            // indistinguishable from an id that does not exist.
            if (attempt.getCandidateId() != null) {
                byAttempt.put(attempt.getId(), attempt.getCandidateId());
            }
        }
        return byAttempt;
    }
}
