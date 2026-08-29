package com.ielts.attempt.infrastructure;

import com.ielts.attempt.domain.AttemptOutboxMessage;
import com.ielts.outbox.AbstractOutboxStore;
import org.springframework.stereotype.Component;

@Component
public class AttemptOutboxStore extends AbstractOutboxStore<AttemptOutboxMessage> {

    public static final String STORE_KEY = "attempt";

    public AttemptOutboxStore(AttemptOutboxRepository repository) {
        super(repository);
    }

    @Override
    public String storeKey() {
        return STORE_KEY;
    }
}
