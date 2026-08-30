-- The same correction the candidate table had in V604, for the same reason and
-- with the same shape: the upper-cased column stays the matching key behind the
-- unique index, and what a person reads comes from beside it.
--
-- It matters a little more here than it did there. A staff address is not only
-- shown in the console header and the user list: it is written into
-- scoring.writing_submissions as the marker of record, so every essay marked so
-- far carries SOMEBODY@SCHOOL.EDU as the person who marked it. Those rows are a
-- record of what happened and are left exactly as they are; what changes is
-- what gets written from now on.
ALTER TABLE admin.admin_users ADD COLUMN display_email character varying(256);

UPDATE admin.admin_users SET display_email = lower(email) WHERE display_email IS NULL;

ALTER TABLE admin.admin_users ALTER COLUMN display_email SET NOT NULL;
