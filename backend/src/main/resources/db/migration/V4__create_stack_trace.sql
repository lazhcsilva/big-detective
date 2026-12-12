CREATE TABLE stack_trace (
    id UUID PRIMARY KEY,
    investigation_id UUID NOT NULL REFERENCES investigation(id),
    content TEXT NOT NULL CHECK (octet_length(content) BETWEEN 1 AND 262144),
    redacted BOOLEAN NOT NULL,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX stack_trace_history_idx ON stack_trace (investigation_id, created_at DESC, id DESC);
