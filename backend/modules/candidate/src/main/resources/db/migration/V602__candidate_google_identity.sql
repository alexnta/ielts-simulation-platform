-- Signing in with Google means an account can exist with no password at all, so
-- the hash becomes optional. An account created by password keeps one; an
-- account created by Google has none, and password sign-in for it fails on the
-- same branch as a wrong password rather than a special case.
ALTER TABLE candidate.candidates ALTER COLUMN password_hash DROP NOT NULL;

-- Google's subject claim, not the email. An email can be changed at the
-- provider and reassigned; the subject is the stable identity, and matching on
-- it is what stops a reassigned address from opening somebody else's account.
ALTER TABLE candidate.candidates ADD COLUMN google_subject character varying(64);

CREATE UNIQUE INDEX ux_candidates_google_subject
    ON candidate.candidates (google_subject)
    WHERE google_subject IS NOT NULL;
