package com.ielts.candidate.infrastructure;

import com.ielts.candidate.domain.Candidate;
import com.ielts.contracts.CandidateDirectory;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Candidate answering, for other modules, who a candidate id belongs to. */
@Service
public class CandidateDirectoryService implements CandidateDirectory {

    private final CandidateRepository candidates;

    public CandidateDirectoryService(CandidateRepository candidates) {
        this.candidates = candidates;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, CandidateSummary> candidatesById(Collection<UUID> candidateIds) {
        if (candidateIds == null || candidateIds.isEmpty()) {
            return Map.of();
        }

        Map<UUID, CandidateSummary> byId = new HashMap<>();
        for (Candidate candidate : candidates.findAllById(candidateIds)) {
            // A deactivated account still marked papers under its own name, so
            // the active flag is not a filter here: hiding the name would leave
            // the marker looking at an essay with no owner.
            byId.put(candidate.getId(), new CandidateSummary(
                    candidate.getId(), candidate.getDisplayName(), candidate.getEmail()));
        }
        return byId;
    }
}
