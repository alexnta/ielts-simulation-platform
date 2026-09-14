package com.ielts.classroom.infrastructure;

import com.ielts.classroom.domain.ClassInvitation;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ClassInvitationRepository extends JpaRepository<ClassInvitation, UUID> {
    Optional<ClassInvitation> findByTokenHash(String tokenHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from ClassInvitation i where i.tokenHash = :tokenHash")
    Optional<ClassInvitation> findByTokenHashForUpdate(@Param("tokenHash") String tokenHash);

    List<ClassInvitation> findByClassIdOrderByCreatedAtDesc(UUID classId);
}
