-- ADR-026: members see and manage only their own profiles; administrators see all.
ALTER TABLE project_profile ADD COLUMN owner_id TEXT;
CREATE INDEX idx_project_profile_owner ON project_profile (owner_id);
