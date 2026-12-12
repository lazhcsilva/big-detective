ALTER TABLE project
    ADD COLUMN description TEXT,
    ADD COLUMN source_path TEXT CHECK (btrim(source_path) <> ''),
    ADD COLUMN updated_at TIMESTAMPTZ,
    ADD COLUMN archived_at TIMESTAMPTZ;

ALTER TABLE project_version
    ADD COLUMN branch TEXT,
    ADD CONSTRAINT revision_not_blank CHECK (btrim(revision) <> '');

ALTER TABLE investigation
    ADD COLUMN observed_behavior TEXT,
    ADD COLUMN updated_at TIMESTAMPTZ,
    ADD CONSTRAINT description_not_blank CHECK (btrim(description) <> ''),
    ADD CONSTRAINT valid_status CHECK (status IN ('CREATED', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED'));

UPDATE project SET updated_at = created_at;
UPDATE investigation SET updated_at = created_at;

ALTER TABLE project ALTER COLUMN updated_at SET DEFAULT now(), ALTER COLUMN updated_at SET NOT NULL;
ALTER TABLE investigation ALTER COLUMN updated_at SET DEFAULT now(), ALTER COLUMN updated_at SET NOT NULL;
