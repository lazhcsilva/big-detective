CREATE TABLE project (
    id UUID PRIMARY KEY,
    name VARCHAR(160) NOT NULL CHECK (btrim(name) <> ''),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE project_version (
    id UUID PRIMARY KEY,
    project_id UUID NOT NULL REFERENCES project(id),
    revision TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (project_id, revision)
);

CREATE TABLE investigation (
    id UUID PRIMARY KEY,
    project_version_id UUID NOT NULL REFERENCES project_version(id),
    title VARCHAR(240) NOT NULL CHECK (btrim(title) <> ''),
    description TEXT NOT NULL,
    expected_behavior TEXT,
    status VARCHAR(32) NOT NULL DEFAULT 'CREATED',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX investigation_version_idx ON investigation(project_version_id);
