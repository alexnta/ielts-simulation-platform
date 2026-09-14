-- Typed class-scoped roles and hashed invitations. Existing staff-owned classes
-- and candidate student rows are preserved by moving authority into class_members.
ALTER TABLE classroom.classes ALTER COLUMN teacher_id DROP NOT NULL;
ALTER TABLE classroom.class_members ADD COLUMN IF NOT EXISTS actor_kind character varying(20);
ALTER TABLE classroom.class_members ADD COLUMN IF NOT EXISTS actor_id uuid;
ALTER TABLE classroom.class_members ADD COLUMN IF NOT EXISTS role character varying(20);

UPDATE classroom.class_members
SET actor_kind = 'Candidate', actor_id = candidate_id, role = 'Student'
WHERE actor_kind IS NULL;

ALTER TABLE classroom.class_members ALTER COLUMN actor_kind SET NOT NULL;
ALTER TABLE classroom.class_members ALTER COLUMN actor_id SET NOT NULL;
ALTER TABLE classroom.class_members ALTER COLUMN role SET NOT NULL;

ALTER TABLE classroom.class_members DROP CONSTRAINT IF EXISTS pk_class_members;
ALTER TABLE classroom.class_members ALTER COLUMN candidate_id DROP NOT NULL;
ALTER TABLE classroom.class_members ADD CONSTRAINT pk_class_members PRIMARY KEY (class_id, actor_kind, actor_id);

INSERT INTO classroom.class_members (class_id, candidate_id, actor_kind, actor_id, role, joined_at)
SELECT id, NULL, 'Staff', teacher_id, 'Owner', created_at
FROM classroom.classes
WHERE teacher_id IS NOT NULL
ON CONFLICT (class_id, actor_kind, actor_id) DO NOTHING;

CREATE INDEX IF NOT EXISTS ix_class_members_actor ON classroom.class_members (actor_kind, actor_id);
CREATE INDEX IF NOT EXISTS ix_class_members_class_role ON classroom.class_members (class_id, role);
ALTER TABLE classroom.class_members ADD CONSTRAINT ck_class_members_actor_kind CHECK (actor_kind IN ('Candidate', 'Staff'));
ALTER TABLE classroom.class_members ADD CONSTRAINT ck_class_members_role CHECK (role IN ('Owner', 'Teacher', 'Student'));
CREATE UNIQUE INDEX ux_class_members_one_owner ON classroom.class_members (class_id) WHERE role = 'Owner';

ALTER TABLE classroom.class_assignments ADD COLUMN IF NOT EXISTS assigned_by_kind character varying(20) NOT NULL DEFAULT 'Staff';

CREATE TABLE classroom.class_invitations (
    id               uuid                     NOT NULL,
    class_id         uuid                     NOT NULL,
    token_hash       character varying(64)    NOT NULL,
    role             character varying(20)    NOT NULL,
    issued_by_kind   character varying(20)    NOT NULL,
    issued_by_id     uuid                     NOT NULL,
    created_at       timestamp with time zone NOT NULL,
    expires_at       timestamp with time zone NOT NULL,
    accepted_at      timestamp with time zone,
    accepted_by_kind character varying(20),
    accepted_by_id   uuid,
    revoked_at       timestamp with time zone,
    CONSTRAINT pk_class_invitations PRIMARY KEY (id),
    CONSTRAINT fk_class_invitations_classes FOREIGN KEY (class_id)
        REFERENCES classroom.classes (id) ON DELETE CASCADE
);
CREATE UNIQUE INDEX ux_class_invitations_token_hash ON classroom.class_invitations (token_hash);
CREATE INDEX ix_class_invitations_class ON classroom.class_invitations (class_id, created_at DESC);
ALTER TABLE classroom.class_invitations ADD CONSTRAINT ck_class_invitations_issued_kind CHECK (issued_by_kind IN ('Candidate', 'Staff'));
ALTER TABLE classroom.class_invitations ADD CONSTRAINT ck_class_invitations_accepted_kind CHECK (accepted_by_kind IS NULL OR accepted_by_kind IN ('Candidate', 'Staff'));
ALTER TABLE classroom.class_invitations ADD CONSTRAINT ck_class_invitations_role CHECK (role IN ('Teacher', 'Student'));
