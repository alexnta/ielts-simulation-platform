-- Which answer-equivalence rules marked a paper. Nullable, and null is the
-- honest value for every report already stored: those were graded before the
-- rules were versioned, and writing 1 into them would claim they were marked
-- under rules that did not exist yet.
--
-- This is also the column to query when deciding what a re-grade would cover.
ALTER TABLE report.attempt_reports
    ADD COLUMN answer_equivalence_version integer;
