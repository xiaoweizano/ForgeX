-- V2.0 shared profiles: a shared profile is visible (and cloneable) by every user.
ALTER TABLE project_profile ADD COLUMN shared BOOLEAN NOT NULL DEFAULT FALSE;
CREATE INDEX idx_project_profile_shared ON project_profile (shared);
