-- Classes, membership and assignment. This module owns the relationships
-- between things other modules own, and nothing else: no exam, no attempt, no
-- account.
--
-- Note what is deliberately absent. teacher_id and candidate_id carry no foreign
-- key, because admin.admin_users and candidate.candidates belong to other
-- modules and a constraint across that line is cross-module table access wearing
-- a different hat -- the same reason attempt.attempts.candidate_id has none.
-- References inside this schema do have them, because they are ours to enforce.
CREATE SCHEMA IF NOT EXISTS classroom;

CREATE TABLE classroom.classes (
    id          uuid                     NOT NULL,
    -- What a student types to get in. Short and unambiguous rather than random
    -- and long: it is read off a whiteboard and typed on a phone.
    join_code   character varying(16)    NOT NULL,
    name        character varying(200)   NOT NULL,
    -- The staff account that owns this class. No foreign key, by design above.
    teacher_id  uuid                     NOT NULL,
    -- An archived class keeps its results and stops accepting joins.
    is_archived boolean                  NOT NULL DEFAULT false,
    created_at  timestamp with time zone NOT NULL,
    CONSTRAINT pk_classes PRIMARY KEY (id)
);

-- The code is what a join looks itself up by, so it has to be unique and it has
-- to be indexed. Rotating a code that has escaped depends on both.
CREATE UNIQUE INDEX ux_classes_join_code ON classroom.classes (join_code);
CREATE INDEX ix_classes_teacher_id ON classroom.classes (teacher_id);

CREATE TABLE classroom.class_members (
    class_id     uuid                     NOT NULL,
    candidate_id uuid                     NOT NULL,
    joined_at    timestamp with time zone NOT NULL,
    CONSTRAINT pk_class_members PRIMARY KEY (class_id, candidate_id),
    CONSTRAINT fk_class_members_classes FOREIGN KEY (class_id)
        REFERENCES classroom.classes (id) ON DELETE CASCADE
);

-- "Which classes is this student in" drives both the student's own list and the
-- authorisation check a teacher's request runs through, so it is not a scan.
CREATE INDEX ix_class_members_candidate_id ON classroom.class_members (candidate_id);

CREATE TABLE classroom.class_assignments (
    class_id        uuid                     NOT NULL,
    exam_id         uuid                     NOT NULL,
    -- The version, not just the exam: a class is set a specific paper, and the
    -- attempt a student sits references the same version. Catalog is not
    -- touched by this row.
    exam_version_id uuid                     NOT NULL,
    assigned_at     timestamp with time zone NOT NULL,
    assigned_by     uuid                     NOT NULL,
    CONSTRAINT pk_class_assignments PRIMARY KEY (class_id, exam_version_id),
    CONSTRAINT fk_class_assignments_classes FOREIGN KEY (class_id)
        REFERENCES classroom.classes (id) ON DELETE CASCADE
);
