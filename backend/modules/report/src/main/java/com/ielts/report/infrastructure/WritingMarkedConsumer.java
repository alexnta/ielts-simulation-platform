package com.ielts.report.infrastructure;

import com.ielts.contracts.IntegrationEventConsumer;
import com.ielts.contracts.IntegrationEventConsumptionResult;
import com.ielts.contracts.IntegrationEventEnvelope;
import com.ielts.contracts.IntegrationEventTypes;
import com.ielts.contracts.PlatformJson;
import com.ielts.contracts.ScoringContractVersions;
import com.ielts.contracts.ScoringContracts.WritingMarkedEventV1;
import com.ielts.report.domain.AttemptReport;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ObjectNode;

/**
 * Applies a human Writing mark to the attempt report. The objective report is
 * created by AttemptGraded on submit, so a mark that arrives first is retried
 * rather than dropped.
 */
@Component
public class WritingMarkedConsumer implements IntegrationEventConsumer {

    private final AttemptReportRepository reports;

    public WritingMarkedConsumer(AttemptReportRepository reports) {
        this.reports = reports;
    }

    @Override
    public String eventType() {
        return IntegrationEventTypes.WRITING_MARKED;
    }

    @Override
    @Transactional
    public IntegrationEventConsumptionResult consume(IntegrationEventEnvelope envelope) {
        WritingMarkedEventV1 marked =
                PlatformJson.MAPPER.readValue(envelope.payloadJson(), WritingMarkedEventV1.class);
        if (marked == null) {
            throw new IllegalStateException("Writing marked event " + envelope.eventId() + " payload is invalid.");
        }
        if (marked.schemaVersion() != ScoringContractVersions.WRITING_MARKED_V1) {
            throw new IllegalStateException("Writing marked event " + envelope.eventId()
                    + " uses unsupported schema version " + marked.schemaVersion() + ".");
        }

        Optional<AttemptReport> found = reports.findById(marked.attemptId());
        if (found.isEmpty()) {
            return IntegrationEventConsumptionResult.RETRY;
        }

        // Stored in the shape the response hands to the client, so nothing has to
        // rewrite it on the way out.
        ObjectNode document = PlatformJson.MAPPER.createObjectNode();
        document.put("schemaVersion", marked.schemaVersion());
        document.put("overallBand", marked.overallBand());
        document.set("markedAtUtc", PlatformJson.MAPPER.valueToTree(marked.occurredAtUtc()));
        document.set("tasks", PlatformJson.MAPPER.valueToTree(marked.tasks()));

        AttemptReport report = found.get();
        report.setWritingMark(document.toString());
        reports.save(report);
        return IntegrationEventConsumptionResult.HANDLED;
    }
}
