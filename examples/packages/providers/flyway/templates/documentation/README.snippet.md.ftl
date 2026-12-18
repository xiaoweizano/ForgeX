## Database migrations (Flyway)

Migrations live in `src/main/resources/db/migration` and are applied automatically on startup.
The baseline `V1__baseline.sql` is empty by design; add `V2__*.sql` and later scripts for every
schema change and keep them under version control. Flyway records applied versions and checksums in
the `flyway_schema_history` table — never edit an applied migration, add a new one.
