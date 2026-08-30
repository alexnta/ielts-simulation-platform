-- Resetting a forgotten password.
--
-- The token is stored hashed, exactly like a password, because this table is a
-- list of ways into accounts: anyone reading it must not be able to use what
-- they read. Single use and short lived for the same reason.
CREATE TABLE candidate.password_resets (
    id           uuid                     NOT NULL,
    candidate_id uuid                     NOT NULL,
    -- SHA-256 of the token that was emailed. The token itself is never stored.
    token_hash   character varying(128)   NOT NULL,
    expires_at   timestamp with time zone NOT NULL,
    used_at      timestamp with time zone,
    created_at   timestamp with time zone NOT NULL,
    CONSTRAINT pk_password_resets PRIMARY KEY (id),
    CONSTRAINT fk_password_resets_candidates FOREIGN KEY (candidate_id)
        REFERENCES candidate.candidates (id) ON DELETE CASCADE
);

-- The lookup the reset endpoint does, and the only one: a token is presented and
-- has to be found. Unique, so two requests can never collide on one hash.
CREATE UNIQUE INDEX ux_password_resets_token_hash ON candidate.password_resets (token_hash);

-- Used to expire a candidate's older outstanding requests when a new one is
-- made, so a link sent to an address that has since been lost cannot be used.
CREATE INDEX ix_password_resets_candidate ON candidate.password_resets (candidate_id, used_at);
