CREATE TABLE report.attempt_reports (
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
    is_band_provisional      boolean                  NOT NULL,
    graded_at_utc            timestamp with time zone NOT NULL,
    -- Shows whether each answer was right, never what the right answer was.
    result_json              jsonb                    NOT NULL,
    -- Filled once every Writing task of the attempt has been marked.
    writing_mark_json        jsonb,
    CONSTRAINT pk_attempt_reports PRIMARY KEY (id)
);

CREATE INDEX ix_attempt_reports_exam_version_id ON report.attempt_reports (exam_version_id);

CREATE TABLE report.pdf_jobs (
    id               uuid                     NOT NULL,
    attempt_id       uuid                     NOT NULL,
    -- Ordinal, matching the .NET enum this was ported from.
    status           integer                  NOT NULL,
    created_at_utc   timestamp with time zone NOT NULL,
    started_at_utc   timestamp with time zone,
    completed_at_utc timestamp with time zone,
    error            character varying(2000),
    pdf              bytea,
    CONSTRAINT pk_pdf_jobs PRIMARY KEY (id)
);

CREATE INDEX ix_pdf_jobs_attempt_id ON report.pdf_jobs (attempt_id);
-- The worker claims jobs with FOR UPDATE SKIP LOCKED on this index.
CREATE INDEX ix_pdf_jobs_status     ON report.pdf_jobs (status);
