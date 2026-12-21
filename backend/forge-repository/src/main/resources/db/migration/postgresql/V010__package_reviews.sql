-- V2.2 community reviews: one review per account per package, moderated by administrators.
CREATE TABLE package_reviews (
    id TEXT NOT NULL PRIMARY KEY,
    package_type TEXT NOT NULL CHECK (package_type IN ('PROVIDER', 'TEMPLATE')),
    package_id TEXT NOT NULL,
    author TEXT NOT NULL,
    rating INTEGER NOT NULL CHECK (rating BETWEEN 1 AND 5),
    comment TEXT NOT NULL DEFAULT '',
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    UNIQUE (package_type, package_id, author)
);
CREATE INDEX idx_package_reviews_package ON package_reviews (package_type, package_id, updated_at);
