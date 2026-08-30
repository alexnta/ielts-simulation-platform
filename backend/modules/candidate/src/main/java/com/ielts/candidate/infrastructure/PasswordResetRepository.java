package com.ielts.candidate.infrastructure;

import com.ielts.candidate.domain.PasswordReset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PasswordResetRepository extends JpaRepository<PasswordReset, UUID> {

    Optional<PasswordReset> findByTokenHash(String tokenHash);

    /** Outstanding requests for one candidate, so a new one can retire them. */
    List<PasswordReset> findByCandidateIdAndUsedAtIsNull(UUID candidateId);
}
