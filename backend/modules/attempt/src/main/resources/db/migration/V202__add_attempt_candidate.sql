-- An attempt may belong to a candidate account, or to nobody: sitting a test
-- without an account still works, it simply is not kept in a history.
ALTER TABLE attempt.attempts ADD COLUMN candidate_id uuid;
ALTER TABLE attempt.test_sessions ADD COLUMN candidate_id uuid;

-- Drives "my attempts", newest first.
CREATE INDEX ix_attempts_candidate_id_created_at
    ON attempt.attempts (candidate_id, created_at DESC)
    WHERE candidate_id IS NOT NULL;
