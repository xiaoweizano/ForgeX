ALTER TABLE template_package ADD COLUMN capabilities_json TEXT NOT NULL DEFAULT '[]';
ALTER TABLE template_package ADD COLUMN tombstoned INTEGER NOT NULL DEFAULT 0;
ALTER TABLE provider_package ADD COLUMN capabilities_json TEXT NOT NULL DEFAULT '[]';
ALTER TABLE provider_package ADD COLUMN tombstoned INTEGER NOT NULL DEFAULT 0;