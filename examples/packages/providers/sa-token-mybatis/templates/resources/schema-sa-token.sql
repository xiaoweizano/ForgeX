-- Sa-Token authentication provider schema (runs on the template's embedded H2 in PostgreSQL mode).
CREATE TABLE IF NOT EXISTS auth_account (
    username VARCHAR(120) PRIMARY KEY,
    password_hash VARCHAR(120) NOT NULL,
    display_name VARCHAR(200) NOT NULL,
    failed_attempts INT NOT NULL DEFAULT 0,
    locked_until_epoch_second BIGINT NOT NULL DEFAULT 0
);
