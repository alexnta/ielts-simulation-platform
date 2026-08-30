package com.ielts.attempt.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ielts.attempt.domain.AttemptMutations.AnswerMutation;
import com.ielts.attempt.domain.AttemptMutations.BufferedAttemptState;
import com.ielts.attempt.domain.AttemptMutations.MutationAcceptance;
import com.ielts.attempt.domain.AttemptMutations.ReviewMutation;
import com.ielts.attempt.domain.AttemptMutations.SubmissionResult;
import com.ielts.contracts.CatalogExamSnapshot.ExamPartSnapshot;
import com.ielts.contracts.CatalogExamSnapshot.ExamQuestionGroupSnapshot;
import com.ielts.contracts.CatalogExamSnapshot.ExamQuestionSnapshot;
import com.ielts.contracts.CatalogExamSnapshot.ExamSectionSnapshot;
import com.ielts.contracts.CatalogExamSnapshot.PublishedExamSnapshot;
import com.ielts.contracts.PlatformJson;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The rules that decide whether a candidate's answer counts. Every one of these
 * protects work someone did under exam conditions, so they are asserted at the
 * aggregate rather than only through the API.
 */
class AttemptStateTests {

    private static final OffsetDateTime START = OffsetDateTime.of(2026, 8, 25, 12, 0, 0, 0, ZoneOffset.UTC);
    private static final UUID QUESTION_ID = UUID.fromString("60000000-0000-0000-0000-000000000099");

    @Test
    @DisplayName("tracks accepted, duplicate and stale batches per client")
    void tracksBatchesPerClient() {
        Attempt attempt = startedAttempt(3600);

        MutationAcceptance accepted = attempt.applyMutations(
                "browser-a", 2, List.of(answer("first response")), List.of(), START.plusMinutes(1));
        MutationAcceptance duplicate = attempt.applyMutations(
                "browser-a", 2, List.of(answer("first response")), List.of(), START.plusMinutes(2));
        MutationAcceptance stale = attempt.applyMutations(
                "browser-a", 1, List.of(answer("first response")), List.of(), START.plusMinutes(3));

        assertThat(accepted).isEqualTo(MutationAcceptance.ACCEPTED);
        assertThat(duplicate).isEqualTo(MutationAcceptance.DUPLICATE);
        assertThat(stale).isEqualTo(MutationAcceptance.STALE);
        assertThat(attempt.getLastAcceptedSequence()).isEqualTo(2);
    }

    @Test
    @DisplayName("keeps each client's sequence separate")
    void keepsEachClientsSequenceSeparate() {
        Attempt attempt = startedAttempt(3600);

        attempt.applyMutations("browser-a", 5, List.of(answer("from a")), List.of(), START.plusMinutes(1));
        // A second tab starts its own numbering; that is not a stale batch.
        MutationAcceptance second =
                attempt.applyMutations("browser-b", 1, List.of(answer("from b")), List.of(), START.plusMinutes(2));

        assertThat(second).isEqualTo(MutationAcceptance.ACCEPTED);
        assertThat(attempt.getLastAcceptedSequence()).isEqualTo(5);
        assertThat(attempt.getAnswersJson()).contains("from b");
    }

    @Test
    @DisplayName("expires an attempt whose deadline has passed instead of taking the answer")
    void expiresAtTheDeadline() {
        Attempt attempt = startedAttempt(60);

        MutationAcceptance result = attempt.applyMutations(
                "browser-a", 1, List.of(answer("late")), List.of(), START.plusMinutes(1));

        assertThat(result).isEqualTo(MutationAcceptance.REJECTED);
        assertThat(attempt.getStatus()).isEqualTo(AttemptStatus.EXPIRED);
    }

    @Test
    @DisplayName("takes one snapshot on submit and is idempotent afterwards")
    void submitsOnceAndIsIdempotent() {
        Attempt attempt = startedAttempt(3600);
        attempt.applyMutations(
                "browser-a",
                1,
                List.of(answer("submitted response")),
                List.of(new ReviewMutation(QUESTION_ID, true)),
                START.plusMinutes(1));

        SubmissionResult submitted = attempt.submit("submit-key-1", START.plusMinutes(2));
        SubmissionResult duplicate = attempt.submit("submit-key-1", START.plusMinutes(3));
        SubmissionResult conflict = attempt.submit("submit-key-2", START.plusMinutes(3));

        assertThat(submitted).isEqualTo(SubmissionResult.SUBMITTED);
        assertThat(duplicate).isEqualTo(SubmissionResult.DUPLICATE);
        assertThat(conflict).isEqualTo(SubmissionResult.CONFLICT);
        assertThat(attempt.getStatus()).isEqualTo(AttemptStatus.SUBMITTED);
        assertThat(attempt.getSubmissionJson())
                .contains("submitted response")
                .contains(QUESTION_ID.toString());
    }

    @Test
    @DisplayName("refuses to submit after the deadline")
    void refusesToSubmitAfterTheDeadline() {
        Attempt attempt = startedAttempt(60);

        assertThat(attempt.submit("k", START.plusMinutes(5))).isEqualTo(SubmissionResult.REJECTED);
        assertThat(attempt.getStatus()).isEqualTo(AttemptStatus.EXPIRED);
    }

    @Test
    @DisplayName("seals an attempt that ran out of time so it can still be marked")
    void sealsAnAttemptThatRanOutOfTime() {
        Attempt attempt = startedAttempt(60);
        attempt.applyMutations("browser-a", 1, List.of(answer("written in time")), List.of(), START.plusSeconds(30));

        // Nobody pressed Submit; the clock simply ran out and a sweep found it later.
        boolean sealed = attempt.sealExpired(START.plusMinutes(5));

        assertThat(sealed).isTrue();
        assertThat(attempt.getStatus()).isEqualTo(AttemptStatus.EXPIRED);
        assertThat(attempt.getSubmissionJson()).contains("written in time");
        // Stamped at the deadline, not at whenever the sweep ran, so a late sweep
        // cannot make the attempt look as though it went on past its own clock.
        assertThat(attempt.getSubmittedAtUtc()).isEqualTo(START.plusSeconds(60));
    }

    @Test
    @DisplayName("seals an expired attempt once, however often the sweep sees it")
    void sealsAnExpiredAttemptOnlyOnce() {
        Attempt attempt = startedAttempt(60);

        assertThat(attempt.sealExpired(START.plusMinutes(5))).isTrue();
        // A second sweep, or a second instance of the API, must not enqueue a
        // second marking request for the same paper.
        assertThat(attempt.sealExpired(START.plusMinutes(6))).isFalse();
    }

    @Test
    @DisplayName("leaves an attempt that is still running alone")
    void leavesARunningAttemptAlone() {
        Attempt attempt = startedAttempt(3600);

        assertThat(attempt.sealExpired(START.plusMinutes(5))).isFalse();
        assertThat(attempt.getStatus()).isEqualTo(AttemptStatus.IN_PROGRESS);
        assertThat(attempt.getSubmissionJson()).isNull();
    }

    @Test
    @DisplayName("never re-seals an attempt the candidate submitted")
    void neverResealsASubmittedAttempt() {
        Attempt attempt = startedAttempt(60);
        attempt.applyMutations("browser-a", 1, List.of(answer("submitted by hand")), List.of(), START.plusSeconds(5));
        attempt.submit("key", START.plusSeconds(10));

        assertThat(attempt.sealExpired(START.plusMinutes(5))).isFalse();
        assertThat(attempt.getStatus()).isEqualTo(AttemptStatus.SUBMITTED);
        assertThat(attempt.getSubmittedAtUtc()).isEqualTo(START.plusSeconds(10));
    }

    @Test
    @DisplayName("refuses buffered answers once a submission has been frozen")
    void refusesBufferedAnswersAfterSealing() {
        Attempt attempt = startedAttempt(60);
        attempt.sealExpired(START.plusMinutes(5));

        // A flush arriving after the paper was frozen would change answers that
        // are no longer the ones being marked.
        boolean applied = attempt.applyBufferedState(new BufferedAttemptState(
                Map.of("browser-a", 9L),
                Map.of("browser-a", Map.of(QUESTION_ID.toString(), PlatformJson.MAPPER.readTree("\"too late\""))),
                Map.of(),
                START.plusMinutes(5)));

        assertThat(applied).isFalse();
        assertThat(attempt.getSubmissionJson()).doesNotContain("too late");
    }

    @Test
    @DisplayName("only a created attempt can start")
    void onlyACreatedAttemptCanStart() {
        Attempt attempt = startedAttempt(3600);

        // Starting again is a no-op, so a double click cannot reset the clock.
        attempt.start(START.plusMinutes(10), 3600);
        assertThat(attempt.getTargetEndAtUtc()).isEqualTo(START.plusSeconds(3600));

        attempt.submit("k", START.plusMinutes(1));
        assertThatThrownBy(() -> attempt.start(START.plusMinutes(2), 3600))
                .isInstanceOf(IllegalStateException.class);
    }

    private static Attempt startedAttempt(int durationSeconds) {
        Attempt attempt = Attempt.create("Candidate", snapshot(), "Reading", START);
        attempt.start(START, durationSeconds);
        return attempt;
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
