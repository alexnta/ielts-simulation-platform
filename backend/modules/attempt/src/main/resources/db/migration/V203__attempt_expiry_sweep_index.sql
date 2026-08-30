-- The expiry sweep runs every couple of seconds and asks the same question every
-- time: which attempts are past their deadline with nothing submitted? A partial
-- index answers it from the handful of rows that qualify, rather than walking
-- every attempt ever taken as the table grows over a term.
CREATE INDEX ix_attempts_expiry_sweep
    ON attempt.attempts (target_end_at_utc)
    WHERE submission_json IS NULL AND target_end_at_utc IS NOT NULL;
