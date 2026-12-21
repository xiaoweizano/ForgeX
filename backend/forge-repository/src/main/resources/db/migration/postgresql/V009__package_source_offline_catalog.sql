-- V2.1 offline catalog bundles: the package_source check must accept OFFLINE_CATALOG.
ALTER TABLE package_source DROP CONSTRAINT package_source_source_type_check;
ALTER TABLE package_source ADD CONSTRAINT package_source_source_type_check
    CHECK (source_type IN ('UPLOAD', 'GIT', 'BUILTIN', 'OFFLINE_CATALOG'));
