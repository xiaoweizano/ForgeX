CREATE TABLE platform_setting (
    setting_key TEXT NOT NULL PRIMARY KEY,
    setting_value TEXT NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE capability_definition (
    id TEXT NOT NULL,
    catalog_version TEXT NOT NULL,
    name TEXT NOT NULL,
    description TEXT NOT NULL,
    domain TEXT NOT NULL,
    status TEXT NOT NULL CHECK (status IN ('active', 'planned', 'deprecated')),
    satisfaction TEXT NOT NULL,
    single_primary BOOLEAN NOT NULL,
    allow_supporting BOOLEAN NOT NULL,
    definition_json JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (id, catalog_version)
);

CREATE TABLE template_package (
    instance_id TEXT NOT NULL PRIMARY KEY,
    package_id TEXT NOT NULL,
    version TEXT NOT NULL,
    schema_version TEXT NOT NULL,
    name TEXT NOT NULL,
    description TEXT NOT NULL,
    license TEXT NOT NULL,
    project_kind TEXT NOT NULL,
    manifest_json JSONB NOT NULL,
    manifest_sha256 TEXT NOT NULL,
    archive_storage_key TEXT NOT NULL,
    archive_sha256 TEXT NOT NULL,
    archive_size_bytes BIGINT NOT NULL,
    archive_entry_count INTEGER NOT NULL,
    validation_status TEXT NOT NULL CHECK (validation_status IN ('PENDING', 'VALID', 'INVALID')),
    validation_report_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    lifecycle_status TEXT NOT NULL CHECK (lifecycle_status IN ('DISABLED', 'ENABLED')),
    trust_level TEXT NOT NULL CHECK (trust_level IN ('OFFICIAL', 'USER_APPROVED', 'UNTRUSTED')),
    minimum_forgex_version TEXT NOT NULL,
    installed_by TEXT,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_template_package_version UNIQUE (package_id, version)
);

CREATE INDEX idx_template_package_id ON template_package (package_id);

CREATE TABLE provider_package (
    instance_id TEXT NOT NULL PRIMARY KEY,
    package_id TEXT NOT NULL,
    version TEXT NOT NULL,
    schema_version TEXT NOT NULL,
    name TEXT NOT NULL,
    description TEXT NOT NULL,
    license TEXT NOT NULL,
    category TEXT NOT NULL,
    manifest_json JSONB NOT NULL,
    manifest_sha256 TEXT NOT NULL,
    archive_storage_key TEXT NOT NULL,
    archive_sha256 TEXT NOT NULL,
    archive_size_bytes BIGINT NOT NULL,
    archive_entry_count INTEGER NOT NULL,
    validation_status TEXT NOT NULL CHECK (validation_status IN ('PENDING', 'VALID', 'INVALID')),
    validation_report_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    lifecycle_status TEXT NOT NULL CHECK (lifecycle_status IN ('DISABLED', 'ENABLED')),
    trust_level TEXT NOT NULL CHECK (trust_level IN ('OFFICIAL', 'USER_APPROVED', 'UNTRUSTED')),
    minimum_forgex_version TEXT NOT NULL,
    installed_by TEXT,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_provider_package_version UNIQUE (package_id, version)
);

CREATE INDEX idx_provider_package_id ON provider_package (package_id);

CREATE TABLE package_file (
    instance_id TEXT NOT NULL,
    package_type TEXT NOT NULL CHECK (package_type IN ('provider', 'template')),
    path TEXT NOT NULL,
    sha256 TEXT NOT NULL,
    size_bytes BIGINT NOT NULL,
    PRIMARY KEY (instance_id, path)
);

CREATE TABLE package_source (
    id TEXT NOT NULL PRIMARY KEY,
    instance_id TEXT NOT NULL,
    package_type TEXT NOT NULL CHECK (package_type IN ('provider', 'template')),
    source_type TEXT NOT NULL CHECK (source_type IN ('UPLOAD', 'GIT', 'BUILTIN')),
    source_uri TEXT,
    source_revision TEXT,
    original_filename TEXT,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_package_source_instance ON package_source (instance_id);

CREATE TABLE project_profile (
    id TEXT NOT NULL PRIMARY KEY,
    name TEXT NOT NULL,
    description TEXT,
    spec_json JSONB NOT NULL,
    spec_sha256 TEXT NOT NULL,
    optimistic_version INTEGER NOT NULL DEFAULT 1,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE generation_job (
    id TEXT NOT NULL PRIMARY KEY,
    status TEXT NOT NULL CHECK (status IN ('CREATED', 'VALIDATING', 'RESOLVING', 'PLANNED', 'RENDERING', 'PACKAGING', 'COMPLETED', 'BLOCKED', 'FAILED', 'CANCELLED')),
    template_id TEXT,
    template_version TEXT,
    project_group_id TEXT,
    project_artifact_id TEXT,
    spec_json JSONB NOT NULL,
    spec_sha256 TEXT NOT NULL,
    plan_snapshot_id TEXT,
    client_request_id TEXT,
    error_code TEXT,
    error_message TEXT,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE UNIQUE INDEX uq_generation_job_client_request ON generation_job (client_request_id);
CREATE INDEX idx_generation_job_status_created ON generation_job (status, created_at);

CREATE TABLE generation_plan_snapshot (
    id TEXT NOT NULL PRIMARY KEY,
    job_id TEXT NOT NULL,
    plan_json JSONB NOT NULL,
    plan_sha256 TEXT NOT NULL,
    generator_version TEXT NOT NULL,
    catalog_version TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    FOREIGN KEY (job_id) REFERENCES generation_job (id)
);

CREATE INDEX idx_generation_plan_snapshot_job ON generation_plan_snapshot (job_id);

CREATE TABLE generation_artifact (
    id TEXT NOT NULL PRIMARY KEY,
    job_id TEXT NOT NULL,
    file_name TEXT NOT NULL,
    storage_key TEXT NOT NULL UNIQUE,
    sha256 TEXT NOT NULL,
    size_bytes BIGINT NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    pinned BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL,
    FOREIGN KEY (job_id) REFERENCES generation_job (id)
);

CREATE INDEX idx_generation_artifact_job ON generation_artifact (job_id);
CREATE INDEX idx_generation_artifact_expiry ON generation_artifact (expires_at);

CREATE TABLE build_verification (
    id TEXT NOT NULL PRIMARY KEY,
    job_id TEXT NOT NULL,
    status TEXT NOT NULL CHECK (status IN ('REQUESTED', 'RUNNING', 'PASSED', 'FAILED', 'TIMED_OUT', 'CANCELLED', 'REJECTED')),
    command_profile TEXT NOT NULL,
    exit_code INTEGER,
    duration_ms BIGINT,
    log_storage_key TEXT,
    started_at TIMESTAMPTZ,
    finished_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    FOREIGN KEY (job_id) REFERENCES generation_job (id)
);

CREATE INDEX idx_build_verification_job ON build_verification (job_id);

CREATE TABLE compatibility_catalog (
    version TEXT NOT NULL PRIMARY KEY,
    content_json JSONB NOT NULL,
    sha256 TEXT NOT NULL,
    status TEXT NOT NULL CHECK (status IN ('ACTIVE', 'ARCHIVED')),
    imported_at TIMESTAMPTZ NOT NULL
);

CREATE UNIQUE INDEX uq_compatibility_catalog_active ON compatibility_catalog (status) WHERE status = 'ACTIVE';

CREATE TABLE audit_event (
    id TEXT NOT NULL PRIMARY KEY,
    event_type TEXT NOT NULL,
    actor TEXT,
    subject_type TEXT,
    subject_id TEXT,
    details_json JSONB NOT NULL,
    trace_id TEXT,
    occurred_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_audit_event_occurred ON audit_event (occurred_at);
CREATE INDEX idx_audit_event_subject ON audit_event (subject_type, subject_id);