package com.ielts.attempt.infrastructure;

import com.ielts.attempt.domain.Attempt;
import com.ielts.contracts.AttemptAccessPolicy;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Attempt answering, for other modules, the one question it alone can: whose is this? */
@Service
public class AttemptAccessService implements AttemptAccessPolicy {

    private final AttemptRepository attempts;

    public AttemptAccessService(AttemptRepository attempts) {
        this.attempts = attempts;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean mayAccess(UUID attemptId, UUID callerCandidateId) {
        Optional<Attempt> found = attempts.findById(attemptId);
        // Unknown ids are the caller's own lookup to fail; refusing here would
        // make this a way to ask which attempt ids exist.
        return found.isEmpty() || found.get().isAccessibleBy(callerCandidateId);
    }
}
