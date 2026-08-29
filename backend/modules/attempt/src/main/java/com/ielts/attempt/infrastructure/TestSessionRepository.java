package com.ielts.attempt.infrastructure;

import com.ielts.attempt.domain.TestSession;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TestSessionRepository extends JpaRepository<TestSession, UUID> {
}
