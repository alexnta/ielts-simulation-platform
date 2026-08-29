package com.ielts.scoring.infrastructure;

import com.ielts.contracts.CatalogAnswerKeyProvider;
import com.ielts.contracts.CatalogAnswerKeyProvider.CatalogQuestionAnswerKeyV1;
import com.ielts.contracts.IntegrationEventConsumptionResult;
import com.ielts.contracts.IntegrationEventEnvelope;
import com.ielts.contracts.IntegrationEventTypes;
import com.ielts.contracts.PlatformJson;
import com.ielts.contracts.ScoringContractVersions;
import com.ielts.contracts.ScoringContracts.AttemptSubmissionSnapshotV1;
import com.ielts.contracts.ScoringContracts.GradedAttemptResultV1;
import com.ielts.outbox.OutboxSignal;
import com.ielts.scoring.domain.BandConversionTable;
import com.ielts.scoring.domain.GradedAttempt;
import com.ielts.scoring.domain.ObjectiveGrader;
import com.ielts.scoring.domain.ScoringInboxMessage;
import com.ielts.scoring.domain.ScoringOutboxMessage;
import com.ielts.scoring.domain.WritingSubmission;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

/** Marks a submitted attempt and tells the rest of the platform the result. */
@Service
public class ScoringService {

    /** The event Attempt publishes; only the fields Scoring reads are declared. */
    public record AttemptSubmittedEventV1(
            UUID eventId,
            String eventType,
            int schemaVersion,
            OffsetDateTime occurredAtUtc,
            UUID correlationId,
            UUID causationId,
            UUID aggregateId,
            String submissionJson) {
    }

    /** The event Scoring publishes once an attempt has an objective result. */
    public record AttemptGradedEventV1(
            UUID eventId,
            String eventType,
            int schemaVersion,
            OffsetDateTime occurredAtUtc,
            UUID correlationId,
            UUID causationId,
            UUID aggregateId,
            String gradedResultJson) {
    }

    private final GradedAttemptRepository gradedAttempts;
    private final ScoringInboxRepository inbox;
    private final ScoringOutboxRepository outbox;
    private final WritingSubmissionRepository writingSubmissions;
    private final CatalogAnswerKeyProvider catalogAnswerKeys;
    private final OutboxSignal outboxSignal;

    public ScoringService(
            GradedAttemptRepository gradedAttempts,
            ScoringInboxRepository inbox,
            ScoringOutboxRepository outbox,
            WritingSubmissionRepository writingSubmissions,
            CatalogAnswerKeyProvider catalogAnswerKeys,
            OutboxSignal outboxSignal) {
        this.gradedAttempts = gradedAttempts;
        this.inbox = inbox;
        this.outbox = outbox;
        this.writingSubmissions = writingSubmissions;
        this.catalogAnswerKeys = catalogAnswerKeys;
        this.outboxSignal = outboxSignal;
    }

    @Transactional
    public IntegrationEventConsumptionResult consumeAttemptSubmitted(IntegrationEventEnvelope envelope) {
        AttemptSubmittedEventV1 submittedEvent =
                PlatformJson.MAPPER.readValue(envelope.payloadJson(), AttemptSubmittedEventV1.class);
        AttemptSubmissionSnapshotV1 submission = submittedEvent == null
                ? null
                : PlatformJson.MAPPER.readValue(submittedEvent.submissionJson(), AttemptSubmissionSnapshotV1.class);
        if (submission == null || submission.schemaVersion() != ScoringContractVersions.SUBMISSION_SNAPSHOT_V1) {
            throw new IllegalStateException("Attempt submitted event " + envelope.eventId()
                    + " does not contain a supported submission snapshot.");
        }

        // Seen before: the event was redelivered, and grading it again would move a
        // score the candidate may already have been shown.
        if (inbox.existsById(envelope.eventId())) {
            return IntegrationEventConsumptionResult.HANDLED;
        }

        Optional<List<CatalogQuestionAnswerKeyV1>> answerKeys =
                catalogAnswerKeys.getPublishedAnswerKeys(submission.examVersionId());
        if (answerKeys.isEmpty()) {
            // The version is not published yet; wait rather than grade against nothing.
            return IntegrationEventConsumptionResult.RETRY;
        }

        OffsetDateTime gradedAtUtc = OffsetDateTime.now(ZoneOffset.UTC);
        GradedAttemptResultV1 gradedResult =
                ObjectiveGrader.grade(submission, answerKeys.get(), BandConversionTable.V1, gradedAtUtc);
        upsertGradedAttempt(gradedResult);
        enqueueWritingForMarking(submission, answerKeys.get());

        UUID gradedEventId = UUID.randomUUID();
        UUID correlationId = parseUuid(envelope.correlationId()).orElse(gradedEventId);
        AttemptGradedEventV1 gradedEvent = new AttemptGradedEventV1(
                gradedEventId,
                IntegrationEventTypes.ATTEMPT_GRADED,
                ScoringContractVersions.GRADED_ATTEMPT_V1,
                gradedAtUtc,
                correlationId,
                envelope.eventId(),
                submission.attemptId(),
                PlatformJson.MAPPER.writeValueAsString(gradedResult));

        outbox.save(new ScoringOutboxMessage(
                gradedEventId,
                gradedEvent.eventType(),
                gradedEvent.schemaVersion(),
                gradedEvent.aggregateId(),
                gradedEvent.occurredAtUtc(),
                PlatformJson.MAPPER.writeValueAsString(gradedEvent),
                envelope.correlationId(),
                envelope.eventId().toString()));
        inbox.save(new ScoringInboxMessage(
                envelope.eventId(), envelope.eventType(), envelope.aggregateId(), gradedAtUtc));

        // Hand AttemptGraded to Report as soon as this commits, rather than leaving
        // the candidate waiting out an idle poll for their score.
        outboxSignal.notifyAfterCommit(ScoringOutboxStore.STORE_KEY);
        return IntegrationEventConsumptionResult.HANDLED;
    }

    /**
     * Every essay becomes a marking task. Redelivery is safe: a task already queued
     * for this attempt and question is left alone, so a re-consumed event never
     * duplicates a task or resets a mark a teacher already gave.
     */
    private void enqueueWritingForMarking(
            AttemptSubmissionSnapshotV1 submission, List<CatalogQuestionAnswerKeyV1> answerKeys) {
        List<CatalogQuestionAnswerKeyV1> essays = answerKeys.stream()
                .filter(key -> "Essay".equalsIgnoreCase(key.type())
                        && key.sectionType().equalsIgnoreCase(submission.sectionType()))
                .toList();
        if (essays.isEmpty()) {
            return;
        }

        Set<UUID> existing = writingSubmissions.findByAttemptId(submission.attemptId()).stream()
                .map(WritingSubmission::getQuestionId)
                .collect(Collectors.toSet());

        for (CatalogQuestionAnswerKeyV1 essay : essays) {
            if (existing.contains(essay.questionId())) {
                continue;
            }

            JsonNode answer = submission.answers() == null
                    ? null
                    : submission.answers().get(essay.questionId().toString());
            String text = answer != null && answer.isString() ? answer.stringValue() : "";
            writingSubmissions.save(new WritingSubmission(
                    UUID.randomUUID(),
                    submission.attemptId(),
                    submission.examId(),
                    submission.examVersionId(),
                    essay.questionId(),
                    essay.number(),
                    text,
                    countWords(text),
                    submission.submittedAtUtc()));
        }
    }

    static int countWords(String text) {
        String trimmed = text.trim();
        return trimmed.isEmpty() ? 0 : trimmed.split("\\s+").length;
    }

    private void upsertGradedAttempt(GradedAttemptResultV1 gradedResult) {
        String resultJson = PlatformJson.MAPPER.writeValueAsString(gradedResult);
        Optional<GradedAttempt> existing = gradedAttempts.findById(gradedResult.attemptId());
        if (existing.isEmpty()) {
            gradedAttempts.save(new GradedAttempt(
                    gradedResult.attemptId(),
                    gradedResult.examId(),
                    gradedResult.examVersionId(),
                    gradedResult.sectionType(),
                    gradedResult.contentHash(),
                    gradedResult.correctCount(),
                    gradedResult.objectiveQuestionCount(),
                    gradedResult.answeredCount(),
                    gradedResult.band(),
                    gradedResult.bandConversionVersion(),
                    gradedResult.isBandProvisional(),
                    gradedResult.gradedAtUtc(),
                    resultJson));
            return;
        }

        // An older grading arriving late must not overwrite a newer one.
        GradedAttempt graded = existing.get();
        if (!gradedResult.gradedAtUtc().isBefore(graded.getGradedAtUtc())) {
            graded.update(
                    gradedResult.correctCount(),
                    gradedResult.objectiveQuestionCount(),
                    gradedResult.answeredCount(),
                    gradedResult.band(),
                    gradedResult.bandConversionVersion(),
                    gradedResult.isBandProvisional(),
                    gradedResult.gradedAtUtc(),
                    resultJson);
            gradedAttempts.save(graded);
        }
    }

    private static Optional<UUID> parseUuid(String value) {
        try {
            return Optional.of(UUID.fromString(value));
        } catch (IllegalArgumentException | NullPointerException ex) {
            return Optional.empty();
        }
    }
}
