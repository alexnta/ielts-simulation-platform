CREATE TABLE attempt.attempts (
    id                     uuid                     NOT NULL,
    candidate_name         character varying(200),
    exam_id                uuid                     NOT NULL,
    exam_version_id        uuid                     NOT NULL,
    -- Pins the attempt to the exact content it was taken against.
    content_hash           character varying(128)   NOT NULL,
    -- The candidate-safe snapshot: no answer keys.
    snapshot_json          jsonb                    NOT NULL,
    status                 character varying(32)    NOT NULL,
    section_type           character varying(32)    NOT NULL DEFAULT 'Listening',
    answers_json           jsonb                    NOT NULL,
    review_flags_json      jsonb                    NOT NULL DEFAULT '{}'::jsonb,
    -- Autosave ordering: the server accepts a batch only if it moves forward.
    last_accepted_sequence bigint                   NOT NULL,
    client_sequences_json  jsonb                    NOT NULL DEFAULT '{}'::jsonb,
    submit_idempotency_key character varying(128),
    submission_json        jsonb,
    test_session_id        uuid,
    created_at             timestamp with time zone NOT NULL,
    -- The timer is server-authoritative: the client renders these, never sets them.
    started_at_utc         timestamp with time zone,
    target_end_at_utc      timestamp with time zone,
    submitted_at_utc       timestamp with time zone,
    CONSTRAINT pk_attempts PRIMARY KEY (id),
    CONSTRAINT ck_attempts_status CHECK (
        status IN ('Created', 'InProgress', 'Submitted', 'Expired')
    )
);

CREATE INDEX ix_attempts_status          ON attempt.attempts (status);
CREATE INDEX ix_attempts_test_session_id ON attempt.attempts (test_session_id);

CREATE TABLE attempt.test_sessions (
    id                 uuid                     NOT NULL,
    exam_id            uuid                     NOT NULL,
    exam_version_id    uuid                     NOT NULL,
    candidate_name     character varying(200),
    section_order_json jsonb                    NOT NULL,
    attempt_ids_json   jsonb                    NOT NULL,
    current_index      integer                  NOT NULL,
    status             character varying(32)    NOT NULL,
    created_at         timestamp with time zone NOT NULL,
    completed_at_utc   timestamp with time zone,
    CONSTRAINT pk_test_sessions PRIMARY KEY (id)
);

CREATE INDEX ix_test_sessions_status ON attempt.test_sessions (status);

CREATE TABLE attempt.outbox_messages (
    id                   uuid                     NOT NULL,
    event_type           character varying(200)   NOT NULL,
    schema_version       integer                  NOT NULL,
    aggregate_id         uuid                     NOT NULL,
    occurred_at_utc      timestamp with time zone NOT NULL,
    payload_json         jsonb                    NOT NULL,
    processed_at_utc     timestamp with time zone,
    attempts             integer                  NOT NULL DEFAULT 0,
    next_attempt_at_utc  timestamp with time zone,
    last_error           character varying(2000),
    correlation_id       character varying(64),
    causation_id         character varying(64),
    CONSTRAINT pk_attempt_outbox_messages PRIMARY KEY (id)
);

-- One event of a given type per aggregate: makes the write idempotent, so a
-- retried submit cannot enqueue a second grading request.
CREATE UNIQUE INDEX ux_attempt_outbox_messages_aggregate_id_event_type
    ON attempt.outbox_messages (aggregate_id, event_type);
CREATE INDEX ix_attempt_outbox_messages_processed_at_utc
    ON attempt.outbox_messages (processed_at_utc);
