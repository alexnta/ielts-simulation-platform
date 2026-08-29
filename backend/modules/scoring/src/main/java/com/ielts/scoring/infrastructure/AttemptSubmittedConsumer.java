package com.ielts.scoring.infrastructure;

import com.ielts.contracts.IntegrationEventConsumer;
import com.ielts.contracts.IntegrationEventConsumptionResult;
import com.ielts.contracts.IntegrationEventEnvelope;
import com.ielts.contracts.IntegrationEventTypes;
import org.springframework.stereotype.Component;

@Component
public class AttemptSubmittedConsumer implements IntegrationEventConsumer {

    private final ScoringService scoringService;

    public AttemptSubmittedConsumer(ScoringService scoringService) {
        this.scoringService = scoringService;
    }

    @Override
    public String eventType() {
        return IntegrationEventTypes.ATTEMPT_SUBMITTED;
    }

    @Override
    public IntegrationEventConsumptionResult consume(IntegrationEventEnvelope envelope) {
        return scoringService.consumeAttemptSubmitted(envelope);
    }
}
