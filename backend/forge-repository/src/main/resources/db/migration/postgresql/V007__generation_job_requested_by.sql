-- V2.0 team generation history: attribute each job to the requesting account.
ALTER TABLE generation_job ADD COLUMN requested_by TEXT;
CREATE INDEX idx_generation_job_requested_by ON generation_job (requested_by);
