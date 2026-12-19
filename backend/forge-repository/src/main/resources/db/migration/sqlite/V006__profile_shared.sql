-- V2.0 shared profiles: a shared profile is visible (and cloneable) by every user.
ALTER TABLE project_profile ADD COLUMN shared INTEGER NOT NULL DEFAULT 0;
CREATE INDEX idx_project_profile_shared ON project_profile (shared);
