package com.ielts.attempt.infrastructure;

import com.ielts.attempt.domain.Attempt;
import com.ielts.attempt.domain.AttemptStatus;
import com.ielts.attempt.domain.TestSession;
import com.ielts.attempt.domain.TestSessionStatus;
import com.ielts.attempt.infrastructure.AttemptViews.CreateTestSessionCommand;
import com.ielts.attempt.infrastructure.AttemptViews.TestSessionView;
import com.ielts.contracts.CatalogExamSnapshot.ExamSectionSnapshot;
import com.ielts.contracts.CatalogExamSnapshot.PublishedExamSnapshot;
import com.ielts.contracts.CatalogExamSnapshotProvider;
import com.ielts.contracts.CatalogAccess;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sequences a full sitting. Each section is an ordinary attempt with its own
 * deadline and submission, so nothing here changes timer, submit or recovery
 * behaviour — it only decides what comes next.
 */
@Service
public class TestSessionService {

    /** The order a real computer-delivered IELTS sitting runs in. */
    private static final List<String> DEFAULT_ORDER = List.of("Listening", "Reading", "Writing");

    private final TestSessionRepository sessions;
    private final AttemptRepository attempts;
    private final CatalogExamSnapshotProvider snapshots;
    private final CatalogAccess catalogAccess;

    public TestSessionService(
            TestSessionRepository sessions,
            AttemptRepository attempts,
            CatalogExamSnapshotProvider snapshots, CatalogAccess catalogAccess) {
        this.sessions = sessions;
        this.attempts = attempts;
        this.snapshots = snapshots;
        this.catalogAccess = catalogAccess;
    }

    @Transactional
    public Optional<TestSessionView> create(CreateTestSessionCommand command, UUID candidateId) {
        if (!catalogAccess.mayStart(command.examId(), command.examVersionId(), candidateId)) {
            return Optional.empty();
        }
        Optional<PublishedExamSnapshot> found =
                snapshots.getPublishedExamSnapshot(command.examId(), command.examVersionId());
        if (found.isEmpty()) {
            return Optional.empty();
        }

        PublishedExamSnapshot snapshot = found.get();
        List<String> available = snapshot.sections().stream().map(ExamSectionSnapshot::type).toList();
        List<String> requested = command.sections() == null || command.sections().isEmpty()
                ? DEFAULT_ORDER
                : command.sections();
        List<String> sections = requested.stream()
                .filter(section -> available.stream().anyMatch(item -> item.equalsIgnoreCase(section)))
                .toList();
        if (sections.isEmpty()) {
            return Optional.empty();
        }

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        TestSession session = TestSession.create(
                command.examId(), command.examVersionId(), command.candidateName(), sections, now);
        if (candidateId != null) {
            session.attachToCandidate(candidateId);
        }
        sessions.save(session);

        Attempt attempt = startSectionAttempt(session, snapshot, now);
        session.attachAttempt(attempt.getId());
        sessions.save(session);
        return Optional.of(project(session, attempt.getId()));
    }

    @Transactional(readOnly = true)
    public Optional<TestSessionView> get(UUID sessionId, UUID callerCandidateId) {
        return sessions.findById(sessionId)
                .filter(session -> isAccessibleBy(session, callerCandidateId))
                .map(session -> project(session, currentAttemptId(session)));
    }

    /**
     * A sitting nobody signed in for belongs to nobody, as an attempt does. One
     * that does belong to someone is theirs: another caller must not be able to
     * advance it past a section they are still working on.
     */
    private static boolean isAccessibleBy(TestSession session, UUID callerCandidateId) {
        return session.getCandidateId() == null || session.getCandidateId().equals(callerCandidateId);
    }

    /**
     * Moves the sitting on. The current section must already be finished — submitted
     * or expired — so a candidate can never skip past a section that still accepts
     * answers.
     */
    @Transactional
    public Optional<TestSessionView> advance(UUID sessionId, UUID callerCandidateId) {
        Optional<TestSession> found = sessions.findById(sessionId);
        if (found.isEmpty() || !isAccessibleBy(found.get(), callerCandidateId)) {
            return Optional.empty();
        }

        TestSession session = found.get();
        if (session.getStatus() == TestSessionStatus.COMPLETED) {
            return Optional.of(project(session, null));
        }

        if (!catalogAccess.mayStart(session.getExamId(), session.getExamVersionId(), callerCandidateId)) {
            return Optional.empty();
        }

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        UUID currentAttemptId = currentAttemptId(session);
        if (currentAttemptId != null) {
            Optional<Attempt> current = attempts.findById(currentAttemptId);
            if (current.isPresent()) {
                current.get().expire(now);
                attempts.save(current.get());
                if (current.get().getStatus() != AttemptStatus.SUBMITTED
                        && current.get().getStatus() != AttemptStatus.EXPIRED) {
                    // Still live: refuse rather than abandon answers the server accepted.
                    return Optional.of(project(session, currentAttemptId));
                }
            }
        }

        session.advance(now);
        if (session.getStatus() == TestSessionStatus.COMPLETED) {
            sessions.save(session);
            return Optional.of(project(session, null));
        }

        Optional<PublishedExamSnapshot> snapshot =
                snapshots.getPublishedExamSnapshot(session.getExamId(), session.getExamVersionId());
        if (snapshot.isEmpty()) {
            sessions.save(session);
            return Optional.of(project(session, null));
        }

        Attempt next = startSectionAttempt(session, snapshot.get(), now);
        session.attachAttempt(next.getId());
        sessions.save(session);
        return Optional.of(project(session, next.getId()));
    }

    private Attempt startSectionAttempt(TestSession session, PublishedExamSnapshot snapshot, OffsetDateTime now) {
        String sectionType = session.getCurrentSection();
        if (sectionType == null) {
            throw new IllegalStateException("The session has no section left to start.");
        }

        ExamSectionSnapshot section = snapshot.sections().stream()
                .filter(item -> item.type().equalsIgnoreCase(sectionType))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("The section is not present in the snapshot."));

        Attempt attempt = Attempt.create(session.getCandidateName(), snapshot, section.type(), now);
        attempt.attachToSession(session.getId());
        // Each section of a sitting belongs to whoever the session belongs to, so
        // the whole sitting shows up in one history rather than three loose parts.
        if (session.getCandidateId() != null) {
            attempt.attachToCandidate(session.getCandidateId());
        }
        // Started here, not by the client: a sitting's sections run back to back.
        attempt.start(now, section.durationSeconds());
        attempts.save(attempt);
        return attempt;
    }

    private static UUID currentAttemptId(TestSession session) {
        List<UUID> ids = new ArrayList<>(session.getAttemptIds());
        return session.getCurrentIndex() < ids.size() ? ids.get(session.getCurrentIndex()) : null;
    }

    private static TestSessionView project(TestSession session, UUID currentAttemptId) {
        return new TestSessionView(
                session.getId(),
                session.getExamId(),
                session.getExamVersionId(),
                session.getCandidateName(),
                session.getSectionOrder(),
                session.getCurrentIndex(),
                session.getCurrentSection(),
                session.getStatus().displayName(),
                session.getAttemptIds(),
                currentAttemptId);
    }
}
