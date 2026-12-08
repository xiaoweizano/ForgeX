ALTER TABLE generation_job ADD COLUMN diagnostics_json JSONB;
ALTER TABLE generation_job ADD COLUMN report_storage_key TEXT;