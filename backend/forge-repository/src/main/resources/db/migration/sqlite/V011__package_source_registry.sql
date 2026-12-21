-- V2.2 private registries: package provenance gains the REGISTRY source type (SQLite rebuilds the
-- table because its CHECK constraint is part of the table definition).
CREATE TABLE package_source_new (
    id TEXT NOT NULL PRIMARY KEY,
    instance_id TEXT NOT NULL,
    package_type TEXT NOT NULL CHECK (package_type IN ('provider', 'template')),
    source_type TEXT NOT NULL CHECK (source_type IN ('UPLOAD', 'GIT', 'BUILTIN', 'OFFLINE_CATALOG', 'REGISTRY')),
    source_uri TEXT,
    source_revision TEXT,
    original_filename TEXT,
    created_at TEXT NOT NULL
);

INSERT INTO package_source_new (id, instance_id, package_type, source_type, source_uri, source_revision, original_filename, created_at)
    SELECT id, instance_id, package_type, source_type, source_uri, source_revision, original_filename, created_at
    FROM package_source;

DROP TABLE package_source;
ALTER TABLE package_source_new RENAME TO package_source;
CREATE INDEX idx_package_source_instance ON package_source (instance_id);
