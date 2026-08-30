-- Feedback per criterion, alongside the overall comment rather than instead of
-- it. A single box produced advice a candidate could not act on: "work on
-- cohesion" tells them less than a sentence attached to the band they were
-- given for it.
--
-- One JSONB column rather than four text columns: the criteria are a set that
-- belongs together, they are only ever read and written whole, and nothing
-- queries an individual one.
ALTER TABLE scoring.writing_submissions
    ADD COLUMN criterion_feedback_json jsonb;

-- Marker annotations anchored to a quote from the essay. Kept here rather than
-- in the browser like the candidate's own highlights: a mark is written by one
-- person and read by another, so it has to outlive the tab it was made in.
CREATE TABLE scoring.writing_annotations (
    id                     uuid                     NOT NULL,
    writing_submission_id  uuid                     NOT NULL,
    -- The exact text the marker selected, plus enough either side to find it
    -- again. A character offset would move the moment the essay is re-rendered.
    quote                  text                     NOT NULL,
    prefix                 text                     NOT NULL DEFAULT '',
    suffix                 text                     NOT NULL DEFAULT '',
    comment                text                     NOT NULL,
    created_by             character varying(256)   NOT NULL,
    created_at             timestamp with time zone NOT NULL,
    CONSTRAINT pk_writing_annotations PRIMARY KEY (id),
    CONSTRAINT ck_writing_annotations_quote_not_blank CHECK (length(btrim(quote)) > 0),
    CONSTRAINT ck_writing_annotations_comment_not_blank CHECK (length(btrim(comment)) > 0),
    -- CASCADE, unlike the immutable exam tables: an annotation is a note about
    -- one submission and means nothing once that submission is gone.
    CONSTRAINT fk_writing_annotations_submission FOREIGN KEY (writing_submission_id)
        REFERENCES scoring.writing_submissions (id) ON DELETE CASCADE
);

CREATE INDEX ix_writing_annotations_submission
    ON scoring.writing_annotations (writing_submission_id);
