ALTER TABLE investigation ADD COLUMN archived_at TIMESTAMPTZ;

CREATE INDEX investigation_active_history_idx
    ON investigation (created_at DESC, id DESC) WHERE archived_at IS NULL;
