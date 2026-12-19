-- V2.0 team platform foundation (ADR-026): one organization per instance and user accounts.
CREATE TABLE organization (
    id TEXT NOT NULL PRIMARY KEY,
    name TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL
);

INSERT INTO organization (id, name, created_at) VALUES ('default', 'Default organization', NOW());

CREATE TABLE app_user (
    id TEXT NOT NULL PRIMARY KEY,
    org_id TEXT NOT NULL REFERENCES organization(id),
    username TEXT NOT NULL,
    password_hash TEXT NOT NULL,
    display_name TEXT,
    user_role TEXT NOT NULL CHECK (user_role IN ('ADMIN', 'MEMBER')),
    status TEXT NOT NULL CHECK (status IN ('ACTIVE', 'DISABLED')),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE UNIQUE INDEX uq_app_user_username ON app_user (org_id, username);
CREATE INDEX idx_app_user_status ON app_user (status);
