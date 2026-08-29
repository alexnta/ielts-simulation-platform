package com.ielts.scoring.infrastructure;

import com.ielts.outbox.AbstractOutboxStore;
import com.ielts.scoring.domain.ScoringOutboxMessage;
import org.springframework.stereotype.Component;

@Component
public class ScoringOutboxStore extends AbstractOutboxStore<ScoringOutboxMessage> {

    public static final String STORE_KEY = "scoring";

    public ScoringOutboxStore(ScoringOutboxRepository repository) {
        super(repository);
    }

    @Override
    public String storeKey() {
        return STORE_KEY;
    }
}
