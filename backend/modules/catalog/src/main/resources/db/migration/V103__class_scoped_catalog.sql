-- Class-scoped catalog visibility. Existing content stays Public and approved,
-- so the public launcher and historical attempts keep their current behaviour.
ALTER TABLE catalog.exams
    ADD COLUMN visibility character varying(32) NOT NULL DEFAULT 'Public',
    ADD COLUMN owning_class_id uuid,
    ADD COLUMN public_request_state character varying(32) NOT NULL DEFAULT 'Approved';

ALTER TABLE catalog.exams
    ADD CONSTRAINT ck_exams_visibility CHECK (visibility IN ('Public', 'Class'));

ALTER TABLE catalog.exams
    ADD CONSTRAINT ck_exams_public_request_state
        CHECK (public_request_state IN ('NotRequested', 'Pending', 'Approved', 'Rejected'));

ALTER TABLE catalog.exams
    ADD CONSTRAINT ck_exams_class_owner_visibility
        CHECK (visibility = 'Public' OR owning_class_id IS NOT NULL);

CREATE INDEX ix_exams_owning_class_id ON catalog.exams (owning_class_id) WHERE owning_class_id IS NOT NULL;
CREATE INDEX ix_exams_public_request_state ON catalog.exams (public_request_state);
