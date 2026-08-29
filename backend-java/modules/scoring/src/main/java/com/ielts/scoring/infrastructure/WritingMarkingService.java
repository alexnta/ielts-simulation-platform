package com.ielts.scoring.infrastructure;

import com.ielts.contracts.IntegrationEventTypes;
import com.ielts.contracts.PlatformJson;
import com.ielts.contracts.ScoringContractVersions;
import com.ielts.contracts.ScoringContracts.WritingMarkedEventV1;
import com.ielts.contracts.ScoringContracts.WritingTaskMarkV1;
import com.ielts.outbox.OutboxSignal;
import com.ielts.scoring.domain.ScoringOutboxMessage;
import com.ielts.scoring.domain.WritingMarkingMode;
import com.ielts.scoring.domain.WritingMarkingStatus;
import com.ielts.scoring.domain.WritingSubmission;
import com.ielts.scoring.infrastructure.WritingMarkingViews.WritingMarkCommand;
import com.ielts.scoring.infrastructure.WritingMarkingViews.WritingMarkResult;
import com.ielts.scoring.infrastructure.WritingMarkingViews.WritingQueueItem;
import com.ielts.scoring.infrastructure.WritingMarkingViews.WritingSubmissionDetails;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WritingMarkingService {

    private static final BigDecimal TWO = new BigDecimal("2");

    private final WritingSubmissionRepository writingSubmissions;
    private final ScoringOutboxRepository outbox;
    private final OutboxSignal outboxSignal;

    public WritingMarkingService(
            WritingSubmissionRepository writingSubmissions,
            ScoringOutboxRepository outbox,
            OutboxSignal outboxSignal) {
        this.writingSubmissions = writingSubmissions;
        this.outbox = outbox;
        this.outboxSignal = outboxSignal;
    }

    @Transactional(readOnly = true)
    public List<WritingQueueItem> getQueue(String status) {
        WritingMarkingStatus parsed = WritingMarkingStatus.parseOrNull(status);
        List<WritingSubmission> submissions = parsed == null
                ? writingSubmissions.findAllByOrderByStatusAscSubmittedAtUtcAsc()
                : writingSubmissions.findByStatusOrderBySubmittedAtUtcAsc(parsed);

        return submissions.stream()
                .map(item -> new WritingQueueItem(
                        item.getId(),
                        item.getAttemptId(),
                        item.getExamId(),
                        item.getExamVersionId(),
                        item.getQuestionId(),
                        item.getTaskNumber(),
                        item.getWordCount(),
                        item.getSubmittedAtUtc(),
                        item.getStatus().displayName(),
                        item.getOverallBand(),
                        item.getMarkedAtUtc(),
                        item.getMarkedBy()))
                .toList();
    }

    @Transactional(readOnly = true)
    public Optional<WritingSubmissionDetails> get(UUID id) {
        return writingSubmissions.findById(id).map(WritingMarkingService::project);
    }

    @Transactional
    public WritingMarkResult mark(UUID id, WritingMarkCommand command, String markedBy) {
        Optional<WritingSubmission> found = writingSubmissions.findById(id);
        if (found.isEmpty()) {
            return new WritingMarkResult("NotFound", null, List.of("Writing submission not found."));
        }

        WritingSubmission submission = found.get();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        try {
            if ("Criteria".equalsIgnoreCase(command.mode())) {
                if (command.taskAchievement() == null || command.coherenceCohesion() == null
                        || command.lexicalResource() == null || command.grammaticalRange() == null) {
                    return new WritingMarkResult(
                            "Rejected", null, List.of("Criteria marking requires all four bands."));
                }
                submission.markByCriteria(
                        command.taskAchievement(),
                        command.coherenceCohesion(),
                        command.lexicalResource(),
                        command.grammaticalRange(),
                        command.feedback(),
                        markedBy,
                        now);
            } else if ("Overall".equalsIgnoreCase(command.mode())) {
                if (command.overallBand() == null) {
                    return new WritingMarkResult(
                            "Rejected", null, List.of("Overall marking requires an overall band."));
                }
                submission.markOverall(command.overallBand(), command.feedback(), markedBy, now);
            } else {
                return new WritingMarkResult("Rejected", null, List.of("Mode must be 'Criteria' or 'Overall'."));
            }
        } catch (IllegalArgumentException exception) {
            return new WritingMarkResult("Rejected", null, List.of(exception.getMessage()));
        }

        writingSubmissions.save(submission);
        publishWhenAttemptComplete(submission.getAttemptId(), now);
        outboxSignal.notifyAfterCommit(ScoringOutboxStore.STORE_KEY);
        return new WritingMarkResult("Marked", project(submission), List.of());
    }

    /**
     * The candidate sees a Writing band only once every task of the attempt has
     * been marked, so the event goes out on the mark that completes the attempt.
     */
    private void publishWhenAttemptComplete(UUID attemptId, OffsetDateTime now) {
        List<WritingSubmission> tasks = writingSubmissions.findByAttemptId(attemptId);
        if (tasks.isEmpty() || tasks.stream().anyMatch(item -> item.getStatus() != WritingMarkingStatus.MARKED)) {
            return;
        }

        if (outbox.existsByAggregateIdAndEventType(attemptId, IntegrationEventTypes.WRITING_MARKED)) {
            return;
        }

        List<WritingTaskMarkV1> marks = tasks.stream()
                .sorted(Comparator.comparingInt(WritingSubmission::getTaskNumber))
                .map(item -> new WritingTaskMarkV1(
                        item.getQuestionId(),
                        item.getTaskNumber(),
                        item.getWordCount(),
                        item.getMode() == null ? WritingMarkingMode.OVERALL.displayName() : item.getMode().displayName(),
                        item.getTaskAchievement(),
                        item.getCoherenceCohesion(),
                        item.getLexicalResource(),
                        item.getGrammaticalRange(),
                        item.getOverallBand() == null ? BigDecimal.ZERO : item.getOverallBand(),
                        item.getFeedback(),
                        item.getMarkedAtUtc() == null ? now : item.getMarkedAtUtc()))
                .toList();

        // IELTS weights Task 2 double when combining the two Writing tasks.
        BigDecimal weighted = BigDecimal.ZERO;
        BigDecimal weight = BigDecimal.ZERO;
        for (WritingTaskMarkV1 mark : marks) {
            BigDecimal taskWeight = mark.taskNumber() >= 2 ? TWO : BigDecimal.ONE;
            weighted = weighted.add(mark.overallBand().multiply(taskWeight));
            weight = weight.add(taskWeight);
        }
        BigDecimal overall = WritingSubmission.roundToHalfBand(weight.signum() == 0
                ? BigDecimal.ZERO
                : weighted.divide(weight, 10, RoundingMode.HALF_UP));

        UUID eventId = UUID.randomUUID();
        WritingMarkedEventV1 payload = new WritingMarkedEventV1(
                eventId,
                IntegrationEventTypes.WRITING_MARKED,
                ScoringContractVersions.WRITING_MARKED_V1,
                now,
                eventId,
                eventId,
                attemptId,
                attemptId,
                overall,
                marks);

        outbox.save(new ScoringOutboxMessage(
                eventId,
                payload.eventType(),
                payload.schemaVersion(),
                attemptId,
                now,
                PlatformJson.MAPPER.writeValueAsString(payload),
                null,
                null));
    }

    private static WritingSubmissionDetails project(WritingSubmission item) {
        return new WritingSubmissionDetails(
                item.getId(),
                item.getAttemptId(),
                item.getExamId(),
                item.getExamVersionId(),
                item.getQuestionId(),
                item.getTaskNumber(),
                item.getEssayText(),
                item.getWordCount(),
                item.getSubmittedAtUtc(),
                item.getStatus().displayName(),
                item.getMode() == null ? null : item.getMode().displayName(),
                item.getTaskAchievement(),
                item.getCoherenceCohesion(),
                item.getLexicalResource(),
                item.getGrammaticalRange(),
                item.getOverallBand(),
                item.getFeedback(),
                item.getMarkedBy(),
                item.getMarkedAtUtc());
    }
}
