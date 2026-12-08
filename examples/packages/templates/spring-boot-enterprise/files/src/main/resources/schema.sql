-- Baseline schema for the enterprise template; provider-contributed entities are created by
-- Hibernate (ddl-auto=update) and documented in their README blocks.
CREATE TABLE IF NOT EXISTS app_info (
    id BIGINT PRIMARY KEY,
    name VARCHAR(120) NOT NULL
);

INSERT INTO app_info (id, name) VALUES (1, '${project.artifactId}');
