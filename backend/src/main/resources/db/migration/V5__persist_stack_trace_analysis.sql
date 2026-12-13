CREATE TABLE stack_trace_analysis (
    id UUID PRIMARY KEY,
    stack_trace_id UUID NOT NULL REFERENCES stack_trace(id),
    project_version_id UUID NOT NULL REFERENCES project_version(id),
    request_id UUID NOT NULL,
    revision TEXT NOT NULL,
    parser_version TEXT NOT NULL,
    application_packages TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    status TEXT NOT NULL CHECK (status IN ('COMPLETE', 'PARTIAL', 'UNRECOGNIZED')),
    exception_count INT NOT NULL CHECK (exception_count BETWEEN 0 AND 256),
    frame_count INT NOT NULL CHECK (frame_count BETWEEN 0 AND 8192),
    warning_count INT NOT NULL CHECK (warning_count BETWEEN 0 AND 100),
    UNIQUE (stack_trace_id, request_id)
);

CREATE INDEX analysis_history_idx ON stack_trace_analysis (stack_trace_id, created_at DESC, id DESC);
CREATE INDEX analysis_version_idx ON stack_trace_analysis (project_version_id);

CREATE TABLE parsed_exception (
    analysis_id UUID NOT NULL REFERENCES stack_trace_analysis(id),
    header_line INT NOT NULL CHECK (header_line > 0),
    parent_line INT,
    relation TEXT NOT NULL CHECK (relation IN ('ROOT', 'CAUSE', 'SUPPRESSED')),
    depth INT NOT NULL CHECK (depth BETWEEN 0 AND 63),
    qualified_name TEXT NOT NULL,
    message TEXT,
    PRIMARY KEY (analysis_id, header_line),
    FOREIGN KEY (analysis_id, parent_line) REFERENCES parsed_exception(analysis_id, header_line),
    CHECK ((relation = 'ROOT') = (parent_line IS NULL)),
    CHECK ((relation = 'ROOT') = (depth = 0)),
    CHECK (parent_line < header_line)
);

CREATE TABLE stack_frame (
    analysis_id UUID NOT NULL,
    header_line INT NOT NULL,
    frame_position INT NOT NULL CHECK (frame_position > 0),
    trace_line INT NOT NULL CHECK (trace_line > 0),
    marker_line INT CHECK (marker_line > trace_line),
    module_name TEXT,
    class_name TEXT NOT NULL,
    method_name TEXT NOT NULL,
    location TEXT NOT NULL CHECK (location IN ('SOURCE', 'NATIVE', 'UNKNOWN')),
    file_name TEXT,
    line_number INT CHECK (line_number > 0),
    category TEXT NOT NULL,
    classification_rule TEXT NOT NULL,
    matched_prefix TEXT,
    relevance TEXT NOT NULL,
    source_status TEXT NOT NULL,
    relative_path TEXT,
    reasons TEXT NOT NULL,
    PRIMARY KEY (analysis_id, header_line, frame_position),
    FOREIGN KEY (analysis_id, header_line) REFERENCES parsed_exception(analysis_id, header_line),
    CHECK ((location = 'SOURCE') = (file_name IS NOT NULL)),
    CHECK (file_name IS NOT NULL OR line_number IS NULL)
);

CREATE TABLE parsing_warning (
    analysis_id UUID NOT NULL REFERENCES stack_trace_analysis(id),
    ordinal INT NOT NULL CHECK (ordinal > 0),
    code TEXT NOT NULL,
    trace_line INT NOT NULL CHECK (trace_line > 0),
    PRIMARY KEY (analysis_id, ordinal)
);
