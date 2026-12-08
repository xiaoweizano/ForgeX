ALTER TABLE template_package ADD COLUMN capabilities_json JSONB NOT NULL DEFAULT '[]'::jsonb;
ALTER TABLE template_package ADD COLUMN tombstoned BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE provider_package ADD COLUMN capabilities_json JSONB NOT NULL DEFAULT '[]'::jsonb;
ALTER TABLE provider_package ADD COLUMN tombstoned BOOLEAN NOT NULL DEFAULT FALSE;