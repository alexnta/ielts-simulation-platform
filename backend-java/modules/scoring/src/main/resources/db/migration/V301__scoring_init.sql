CREATE TABLE scoring.graded_attempts (
    id                       uuid                     NOT NULL,
    exam_id                  uuid                     NOT NULL,
    exam_version_id          uuid                     NOT NULL,
    section_type             character varying(32)    NOT NULL,
    content_hash             character varying(128)   NOT NULL,
    correct_count            integer                  NOT NULL,
    objective_question_count integer                  NOT NULL,
    answered_count           integer                  NOT NULL,
    band                     numeric(3, 1),
    band_conversion_version  integer                  NOT NULL,
    -- Writing is marked by a teacher, so a band can stand as provisional.
    is_band_provisional      boolean                  NOT NULL,
    graded_at_utc            timestamp with time zone NOT NULL,
    result_json              jsonb                    NOT NULL,
    CONSTRAINT pk_graded_attempts PRIMARY KEY (id)
);

CREATE INDEX ix_graded_attempts_exam_version_id ON scoring.graded_attempts (exam_version_id);

CREATE TABLE scoring.writing_submissions (
    id                 uuid                     NOT NULL,
    attempt_id         uuid                     NOT NULL,
    exam_id            uuid                     NOT NULL,
    exam_version_id    uuid                     NOT NULL,
    question_id        uuid                     NOT NULL,
    task_number        integer                  NOT NULL,
    essay_text         text                     NOT NULL,
    word_count         integer                  NOT NULL,
    submitted_at_utc   timestamp with time zone NOT NULL,
    status             character varying(32)    NOT NULL,
    -- Either the four criteria, or a single overall band.
    mode               character varying(32),
    task_achievement   numeric(3, 1),
    coherence_cohesion numeric(3, 1),
    lexical_resource   numeric(3, 1),
    grammatical_range  numeric(3, 1),
    overall_band       numeric(3, 1),
    feedback           character varying(4000),
    marked_by          character varying(256),
    marked_at_utc      timestamp with time zone,
    CONSTRAINT pk_writing_submissions PRIMARY KEY (id)
);

CREATE UNIQUE INDEX ux_writing_submissions_attempt_id_question_id
    ON scoring.writing_submissions (attempt_id, question_id);
-- Drives the marking queue at /admin/marking, oldest first.
CREATE INDEX ix_writing_submissions_status_submitted_at_utc
    ON scoring.writing_submissions (status, submitted_at_utc);

-- Consumed event ids, so a redelivered event grades an attempt only once.
CREATE TABLE scoring.inbox_messages (
    event_id        uuid                     NOT NULL,
    event_type      character varying(200)   NOT NULL,
    aggregate_id    uuid                     NOT NULL,
    consumed_at_utc timestamp with time zone NOT NULL,
    CONSTRAINT pk_inbox_messages PRIMARY KEY (event_id)
);

CREATE INDEX ix_inbox_messages_aggregate_id ON scoring.inbox_messages (aggregate_id);

CREATE TABLE scoring.outbox_messages (
    id                  uuid                     NOT NULL,
    event_type          character varying(200)   NOT NULL,
    schema_version      integer                  NOT NULL,
    aggregate_id        uuid                     NOT NULL,
    occurred_at_utc     timestamp with time zone NOT NULL,
    payload_json        jsonb                    NOT NULL,
    processed_at_utc    timestamp with time zone,
    attempts            integer                  NOT NULL DEFAULT 0,
    next_attempt_at_utc timestamp with time zone,
    last_error          character varying(2000),
    correlation_id      character varying(64),
    causation_id        character varying(64),
    CONSTRAINT pk_scoring_outbox_messages PRIMARY KEY (id)
);

CREATE UNIQUE INDEX ux_scoring_outbox_messages_aggregate_id_event_type
    ON scoring.outbox_messages (aggregate_id, event_type);
CREATE INDEX ix_scoring_outbox_messages_processed_at_utc
    ON scoring.outbox_messages (processed_at_utc);
