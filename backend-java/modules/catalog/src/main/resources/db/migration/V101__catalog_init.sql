CREATE TABLE catalog.exams (
    id   uuid                   NOT NULL,
    code character varying(100) NOT NULL,
    name character varying(200) NOT NULL,
    type character varying(32)  NOT NULL,
    CONSTRAINT pk_exams PRIMARY KEY (id)
);

CREATE UNIQUE INDEX ux_exams_code ON catalog.exams (code);

CREATE TABLE catalog.exam_versions (
    id             uuid                     NOT NULL,
    exam_id        uuid                     NOT NULL,
    version_number integer                  NOT NULL,
    status         character varying(32)    NOT NULL,
    content_hash   character varying(128)   NOT NULL,
    published_at   timestamp with time zone,
    created_at     timestamp with time zone NOT NULL,
    CONSTRAINT pk_exam_versions PRIMARY KEY (id),
    CONSTRAINT ck_exam_versions_version_number_positive CHECK (version_number > 0),
    -- RESTRICT, not CASCADE: a published version is immutable because attempts
    -- reference it, so an exam with versions must never vanish underneath them.
    CONSTRAINT fk_exam_versions_exams FOREIGN KEY (exam_id)
        REFERENCES catalog.exams (id) ON DELETE RESTRICT
);

CREATE UNIQUE INDEX ux_exam_versions_exam_id_version_number
    ON catalog.exam_versions (exam_id, version_number);

CREATE TABLE catalog.sections (
    id               uuid                  NOT NULL,
    exam_version_id  uuid                  NOT NULL,
    type             character varying(32) NOT NULL,
    duration_seconds integer               NOT NULL,
    display_order    integer               NOT NULL,
    CONSTRAINT pk_sections PRIMARY KEY (id),
    CONSTRAINT ck_sections_duration_positive CHECK (duration_seconds > 0),
    CONSTRAINT fk_sections_exam_versions FOREIGN KEY (exam_version_id)
        REFERENCES catalog.exam_versions (id) ON DELETE CASCADE
);

CREATE UNIQUE INDEX ux_sections_exam_version_id_display_order
    ON catalog.sections (exam_version_id, display_order);
CREATE UNIQUE INDEX ux_sections_exam_version_id_type
    ON catalog.sections (exam_version_id, type);

CREATE TABLE catalog.parts (
    id            uuid                   NOT NULL,
    section_id    uuid                   NOT NULL,
    number        integer                NOT NULL,
    title         character varying(200) NOT NULL,
    display_order integer                NOT NULL,
    CONSTRAINT pk_parts PRIMARY KEY (id),
    CONSTRAINT ck_parts_number_positive CHECK (number > 0),
    CONSTRAINT fk_parts_sections FOREIGN KEY (section_id)
        REFERENCES catalog.sections (id) ON DELETE CASCADE
);

CREATE UNIQUE INDEX ux_parts_section_id_display_order ON catalog.parts (section_id, display_order);
CREATE UNIQUE INDEX ux_parts_section_id_number        ON catalog.parts (section_id, number);

CREATE TABLE catalog.question_groups (
    id           uuid                    NOT NULL,
    part_id      uuid                    NOT NULL,
    title        character varying(200)  NOT NULL,
    instructions character varying(2000) NOT NULL,
    content_json jsonb                   NOT NULL,
    CONSTRAINT pk_question_groups PRIMARY KEY (id),
    CONSTRAINT fk_question_groups_parts FOREIGN KEY (part_id)
        REFERENCES catalog.parts (id) ON DELETE CASCADE
);

CREATE INDEX ix_question_groups_part_id ON catalog.question_groups (part_id);

CREATE TABLE catalog.questions (
    id                uuid                  NOT NULL,
    question_group_id uuid                  NOT NULL,
    number            integer               NOT NULL,
    type              character varying(32) NOT NULL,
    definition_json   jsonb                 NOT NULL,
    -- Server-only. Answer keys never appear in a candidate snapshot, a score
    -- report, or the post-submission review.
    answer_key_json   jsonb                 NOT NULL,
    display_order     integer               NOT NULL,
    CONSTRAINT pk_questions PRIMARY KEY (id),
    CONSTRAINT ck_questions_number_positive CHECK (number > 0),
    CONSTRAINT fk_questions_question_groups FOREIGN KEY (question_group_id)
        REFERENCES catalog.question_groups (id) ON DELETE CASCADE
);

CREATE UNIQUE INDEX ux_questions_question_group_id_display_order
    ON catalog.questions (question_group_id, display_order);
CREATE UNIQUE INDEX ux_questions_question_group_id_number
    ON catalog.questions (question_group_id, number);
