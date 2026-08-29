-- The schema is created here rather than alongside the others in V001, because
-- V001 has already run everywhere: an applied migration is never edited, so a
-- module added later brings its own schema with it.
CREATE SCHEMA IF NOT EXISTS candidate;

CREATE TABLE candidate.candidates (
    id            uuid                     NOT NULL,
    -- Stored upper-cased, so sign-in is case-insensitive without a functional index.
    email         character varying(256)   NOT NULL,
    display_name  character varying(200)   NOT NULL,
    -- PBKDF2-SHA256, the same format the staff accounts use.
    password_hash character varying(512)   NOT NULL,
    is_active     boolean                  NOT NULL DEFAULT true,
    -- Bumped to revoke every token already issued to this account.
    token_version integer                  NOT NULL DEFAULT 0,
    created_at    timestamp with time zone NOT NULL,
    last_login_at timestamp with time zone,
    CONSTRAINT pk_candidates PRIMARY KEY (id)
);

CREATE UNIQUE INDEX ux_candidates_email ON candidate.candidates (email);
