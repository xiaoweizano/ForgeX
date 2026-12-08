-- Baseline schema placeholder; providers may add their own tables through schema contributions.
-- Spring Data JPA with ddl-auto=update creates entity tables automatically in development.
CREATE TABLE IF NOT EXISTS app_info (
    id INTEGER PRIMARY KEY,
    name VARCHAR(120) NOT NULL
);