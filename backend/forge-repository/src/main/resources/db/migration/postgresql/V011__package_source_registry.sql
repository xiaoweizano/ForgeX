-- V2.2 private registries: package provenance gains the REGISTRY source type.
ALTER TABLE package_source DROP CONSTRAINT package_source_source_type_check;
ALTER TABLE package_source ADD CONSTRAINT package_source_source_type_check
    CHECK (source_type IN ('UPLOAD', 'GIT', 'BUILTIN', 'OFFLINE_CATALOG', 'REGISTRY'));
