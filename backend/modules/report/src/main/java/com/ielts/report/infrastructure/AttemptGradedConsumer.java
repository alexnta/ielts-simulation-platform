package com.ielts.report.infrastructure;

import com.ielts.contracts.IntegrationEventConsumer;
import com.ielts.contracts.IntegrationEventConsumptionResult;
import com.ielts.contracts.IntegrationEventEnvelope;
import com.ielts.contracts.IntegrationEventTypes;
import com.ielts.contracts.PlatformJson;
import com.ielts.contracts.ScoringContractVersions;
import com.ielts.contracts.ScoringContracts.GradedAttemptResultV1;
import com.ielts.report.domain.AttemptReport;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Builds the candidate's report from the objective result Scoring published. */
@Component
public class AttemptGradedConsumer implements IntegrationEventConsumer {

    /** Only the fields Report reads are declared. */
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

    private final AttemptReportRepository reports;

    public AttemptGradedConsumer(AttemptReportRepository reports) {
        this.reports = reports;
    }

    @Override
    public String eventType() {
        return IntegrationEventTypes.ATTEMPT_GRADED;
    }

    @Override
    @Transactional
    public IntegrationEventConsumptionResult consume(IntegrationEventEnvelope envelope) {
        AttemptGradedEventV1 gradedEvent =
                PlatformJson.MAPPER.readValue(envelope.payloadJson(), AttemptGradedEventV1.class);
        if (gradedEvent == null) {
            throw new IllegalStateException("Attempt graded event " + envelope.eventId() + " payload is invalid.");
        }

        GradedAttemptResultV1 gradedResult =
                PlatformJson.MAPPER.readValue(gradedEvent.gradedResultJson(), GradedAttemptResultV1.class);
        if (gradedResult == null || gradedResult.schemaVersion() != ScoringContractVersions.GRADED_ATTEMPT_V1) {
            throw new IllegalStateException("Attempt graded event " + envelope.eventId()
                    + " does not contain a supported graded result.");
        }

        Optional<AttemptReport> existing = reports.findById(gradedResult.attemptId());
        if (existing.isEmpty()) {
            reports.save(new AttemptReport(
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
                    gradedResult.answerEquivalenceVersion(),
                    gradedResult.isBandProvisional(),
                    gradedResult.gradedAtUtc(),
                    gradedEvent.gradedResultJson()));
        } else if (!gradedResult.gradedAtUtc().isBefore(existing.get().getGradedAtUtc())) {
            // A late redelivery of an older grading must not move a newer score.
            AttemptReport report = existing.get();
            report.update(
                    gradedResult.correctCount(),
                    gradedResult.objectiveQuestionCount(),
                    gradedResult.answeredCount(),
                    gradedResult.band(),
                    gradedResult.bandConversionVersion(),
                    gradedResult.answerEquivalenceVersion(),
                    gradedResult.isBandProvisional(),
                    gradedResult.gradedAtUtc(),
                    gradedEvent.gradedResultJson());
            reports.save(report);
        }

        return IntegrationEventConsumptionResult.HANDLED;
    }
}
