-- V2.0 private catalogs: member submissions stay private to their submitter (and administrators)
-- until an administrator approves them into the shared organization catalog.
ALTER TABLE template_package ADD COLUMN visibility TEXT NOT NULL DEFAULT 'SHARED';
ALTER TABLE provider_package ADD COLUMN visibility TEXT NOT NULL DEFAULT 'SHARED';
CREATE INDEX idx_template_package_visibility ON template_package (visibility);
CREATE INDEX idx_provider_package_visibility ON provider_package (visibility);