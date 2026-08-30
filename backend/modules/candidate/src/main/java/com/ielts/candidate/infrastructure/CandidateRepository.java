package com.ielts.candidate.infrastructure;

import com.ielts.candidate.domain.Candidate;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CandidateRepository extends JpaRepository<Candidate, UUID> {

    Optional<Candidate> findByEmail(String email);

    Optional<Candidate> findByGoogleSubject(String googleSubject);

    boolean existsByEmail(String email);

    boolean existsByIdAndActiveTrueAndTokenVersion(UUID id, int tokenVersion);
}
