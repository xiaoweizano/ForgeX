-- RBAC provider schema (runs on the template's embedded H2 in PostgreSQL mode).
CREATE TABLE IF NOT EXISTS rbac_role (
    code VARCHAR(80) PRIMARY KEY,
    name VARCHAR(160) NOT NULL,
    built_in BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE TABLE IF NOT EXISTS rbac_permission (
    code VARCHAR(120) PRIMARY KEY,
    description VARCHAR(300) NOT NULL
);

CREATE TABLE IF NOT EXISTS rbac_account_role (
    id VARCHAR(200) PRIMARY KEY,
    account VARCHAR(120) NOT NULL,
    role_code VARCHAR(80) NOT NULL,
    CONSTRAINT uq_rbac_account_role UNIQUE (account, role_code)
);

CREATE TABLE IF NOT EXISTS rbac_role_permission (
    id VARCHAR(220) PRIMARY KEY,
    role_code VARCHAR(80) NOT NULL,
    permission_code VARCHAR(120) NOT NULL,
    CONSTRAINT uq_rbac_role_permission UNIQUE (role_code, permission_code)
);

CREATE INDEX IF NOT EXISTS idx_rbac_account_role_account ON rbac_account_role (account);
CREATE INDEX IF NOT EXISTS idx_rbac_role_permission_role ON rbac_role_permission (role_code);
