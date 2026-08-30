-- The address is stored upper-cased so sign-in can be case-insensitive against a
-- plain unique index. That is the right key and it stays what lookups use.
--
-- What was wrong is reading it back out. The candidate's own account panel, the
-- marking queue and the "to" line of a password-reset email all take the same
-- column, so every address was shown to a human as NGUYEN@EXAMPLE.COM.
--
-- The typed form is kept beside it. Rows written before this column existed
-- cannot have theirs recovered - upper-casing has no inverse - so they are
-- back-filled lower-cased, which is what nearly everybody types anyway.
ALTER TABLE candidate.candidates ADD COLUMN display_email character varying(256);

UPDATE candidate.candidates SET display_email = lower(email) WHERE display_email IS NULL;

ALTER TABLE candidate.candidates ALTER COLUMN display_email SET NOT NULL;
