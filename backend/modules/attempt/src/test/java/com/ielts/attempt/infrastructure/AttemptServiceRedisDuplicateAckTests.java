package com.ielts.attempt.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ielts.attempt.domain.Attempt;
import com.ielts.attempt.domain.AttemptMutations.AnswerMutation;
import com.ielts.contracts.CatalogExamSnapshot.ExamPartSnapshot;
import com.ielts.contracts.CatalogExamSnapshot.ExamQuestionGroupSnapshot;
import com.ielts.contracts.CatalogExamSnapshot.ExamQuestionSnapshot;
import com.ielts.contracts.CatalogExamSnapshot.ExamSectionSnapshot;
import com.ielts.contracts.CatalogExamSnapshot.PublishedExamSnapshot;
import com.ielts.contracts.CatalogExamSnapshotProvider;
import com.ielts.contracts.PlatformJson;
import com.ielts.outbox.OutboxSignal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionTemplate;

class AttemptServiceRedisDuplicateAckTests {

    private static final UUID QUESTION_ID = UUID.fromString("60000000-0000-0000-0000-000000000099");

    @Test
    @DisplayName("duplicate buffered batch reports Redis-accepted sequence while PostgreSQL is still behind")
    void duplicateBufferedBatchReportsBufferedSequenceWhenPostgresIsBehind() {
        OffsetDateTime start = OffsetDateTime.now(ZoneOffset.UTC);
        PublishedExamSnapshot snapshot = snapshot();
        Attempt attempt = Attempt.create("Candidate", snapshot, "Reading", start);
        attempt.start(start, 3600);
        attempt.applyMutations("browser-a", 2, List.of(answer("persisted")), List.of(), start.plusSeconds(10));

        AttemptRepository attempts = mock(AttemptRepository.class);
        AttemptRedisBuffer redisBuffer = mock(AttemptRedisBuffer.class);
        when(redisBuffer.isAvailable()).thenReturn(true);
        when(redisBuffer.getClientSequence(attempt.getId(), "browser-a")).thenReturn(7L);
        when(attempts.findById(attempt.getId())).thenReturn(Optional.of(attempt));

        AttemptService service = new AttemptService(
                attempts,
                mock(AttemptOutboxRepository.class),
                mock(CatalogExamSnapshotProvider.class),
                mock(com.ielts.contracts.CatalogAccess.class),
                redisBuffer,
                mock(AttemptBufferFlusher.class),
                mock(OutboxSignal.class),
                mock(TransactionTemplate.class));

        var result = service.saveAnswers(
                attempt.getId(),
                new AttemptViews.SaveAnswersCommand("browser-a", 7, List.of(answer("buffered")), List.of()),
                null);

        assertThat(result).isPresent();
        assertThat(result.get().accepted()).isFalse();
        assertThat(result.get().outcome()).isEqualTo("Duplicate");
        assertThat(result.get().status()).isEqualTo("InProgress");
        assertThat(result.get().acceptedSequence()).isEqualTo(7);
        assertThat(result.get().durableState()).isEqualTo("Buffered");
        verify(redisBuffer).getClientSequence(attempt.getId(), "browser-a");
    }

    private static AnswerMutation answer(String value) {
        return new AnswerMutation(QUESTION_ID, PlatformJson.MAPPER.readTree("\"" + value + "\""));
    }

    private static PublishedExamSnapshot snapshot() {
        ExamQuestionSnapshot question = new ExamQuestionSnapshot(QUESTION_ID, 1, "GapFill", "{}", 1);
        ExamQuestionGroupSnapshot group = new ExamQuestionGroupSnapshot(
                UUID.randomUUID(), "Group", "Instructions", "{}", List.of(question));
        ExamPartSnapshot part = new ExamPartSnapshot(UUID.randomUUID(), 1, "Part 1", 1, List.of(group));
        ExamSectionSnapshot section = new ExamSectionSnapshot(UUID.randomUUID(), "Reading", 3600, 1, List.of(part));
        return new PublishedExamSnapshot(
                1,
                UUID.fromString("10000000-0000-0000-0000-000000000099"),
                "TEST",
                "Test exam",
                UUID.randomUUID(),
                1,
                "hash",
                List.of(section));
    }
}
