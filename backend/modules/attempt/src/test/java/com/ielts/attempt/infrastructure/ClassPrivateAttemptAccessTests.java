package com.ielts.attempt.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.ielts.contracts.CatalogAccess;
import com.ielts.contracts.CatalogExamSnapshotProvider;
import com.ielts.outbox.OutboxSignal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionTemplate;

class ClassPrivateAttemptAccessTests {
    private final CatalogAccess access = mock(CatalogAccess.class);
    private final CatalogExamSnapshotProvider snapshots = mock(CatalogExamSnapshotProvider.class);
    private final AttemptRepository attempts = mock(AttemptRepository.class);
    private final UUID exam = UUID.randomUUID();
    private final UUID version = UUID.randomUUID();

    @Test
    void unauthorizedStandaloneCreationDoesNotReadOrPersistContent() {
        AttemptService service = new AttemptService(attempts, mock(AttemptOutboxRepository.class), snapshots,
                access, mock(AttemptRedisBuffer.class), mock(AttemptBufferFlusher.class),
                mock(OutboxSignal.class), mock(TransactionTemplate.class));
        assertThat(service.create(new AttemptViews.CreateAttemptCommand(exam, version, "Guest", "Reading", null)))
                .isEmpty();
        verify(access).mayStart(exam, version, null);
        verifyNoInteractions(snapshots, attempts);
    }

    @Test
    void unauthorizedFullSessionDoesNotReadOrPersistContent() {
        TestSessionRepository sessions = mock(TestSessionRepository.class);
        TestSessionService service = new TestSessionService(sessions, attempts, snapshots, access);
        UUID outsider = UUID.randomUUID();
        assertThat(service.create(new AttemptViews.CreateTestSessionCommand(exam, version, "Outsider", List.of()), outsider))
                .isEmpty();
        verify(access).mayStart(exam, version, outsider);
        verifyNoInteractions(snapshots, attempts, sessions);
    }
    @Test
    void removedMemberCannotAdvanceToAnotherPrivateSection() {
        TestSessionRepository sessions = mock(TestSessionRepository.class);
        TestSessionService service = new TestSessionService(sessions, attempts, snapshots, access);
        UUID candidate = UUID.randomUUID();
        var session = com.ielts.attempt.domain.TestSession.create(exam, version, "Learner",
                List.of("Reading", "Writing"), java.time.OffsetDateTime.now());
        session.attachToCandidate(candidate);
        when(sessions.findById(session.getId())).thenReturn(java.util.Optional.of(session));
        assertThat(service.advance(session.getId(), candidate)).isEmpty();
        assertThat(session.getCurrentIndex()).isZero();
        verifyNoInteractions(snapshots, attempts);
        verify(sessions, never()).save(any());
    }

}
