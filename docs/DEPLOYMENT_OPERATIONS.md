# Deployment and Operations

## 1. Runtime modes

### Local mode
- Single user.
- SQLite.
- Local filesystem package/artifact storage.
- Suitable for desktop-local or localhost use.
- No team collaboration assumptions.

### Server/self-hosted mode
- PostgreSQL.
- Shared package and artifact storage.
- Authentication and authorization.
- Reverse proxy/TLS.
- Backups and operational monitoring.

The application should use the same domain/core modules in both modes.

## 2. Configuration

Externalize:
- database URL and credentials
- storage root
- package import limits
- generation workspace root
- artifact retention
- build verification timeout and resource limits
- allowed Git hosts
- CORS/origin policy
- platform authentication settings
- log level

Provide `.env.example` with placeholders only.

## 3. Storage layout

```text
data/
  packages/
    providers/
    templates/
  generations/
    workspaces/
    artifacts/
  backups/
  logs/
```

Use generated storage keys, not user-controlled paths. Add retention and cleanup jobs.

## 4. Docker

Provided files:

- `Dockerfile` — backend image: multi-stage Maven build (dependency layer cached separately),
  JRE 21 runtime with Maven installed for local-mode build verification, non-`root` user, health
  check on `/api/v1/system/health`.
- `frontend.Dockerfile` — nginx image that serves the built SPA (`try_files` history fallback) and
  proxies `/api/` to the `app` container; `deploy/nginx-frontend.conf` holds the server block.
- `docker-compose.yml` — default profile runs local mode (single container, SQLite on a persistent
  volume). The `server` profile adds PostgreSQL 16 and the nginx frontend (`docker compose
  --profile server up`; set `FORGEX_DB_URL` to the PostgreSQL JDBC URL and
  `FORGEX_DB_PASSWORD`).

Operational notes:

- Migrations run on controlled startup; the migration runner refuses checksum mismatches, so never
  edit an applied migration — append a new one.
- Back up the volume (`forgex-data`) and the PostgreSQL database; restore into a clean container and
  verify `/api/v1/system/health` plus a sample generation before switching traffic.
- Build verification runs as a subprocess inside the `app` container in local mode; resource limits
  come from the container runtime (`mem_limit`, `cpus`) rather than in-process quotas.
- The images have not been built in the development environment (no Docker daemon); validate
  `docker compose build && docker compose up` in CI or on the deployment host before release.

## 5. Backup and recovery

Back up:
- relational database
- provider/template package archives
- project profiles
- generation metadata
- artifacts if retention policy requires them

Test restoration, not merely backup creation.

### 5.1 Rollback and restore drill (V3.3)

Platform migrations are forward-only and checksummed; rollback is a backup/restore procedure.
`scripts/ops-drills.sh` automates the host-side commands; run these drills on a deployment host and
record the result before release:

- **SQLite (local mode)** — stop the app, run
  `scripts/ops-drills.sh sqlite-backup <data>/forgex.db forgex.backup.db`, upgrade and verify; to
  roll back run `scripts/ops-drills.sh sqlite-restore forgex.backup.db <data>/forgex.db` and start
  the app so pending migrations re-apply. The same procedure is automated in
  `MigrationRollbackDrillTest` (V010 → backup → V011 → restore → re-apply, data preserved).
- **PostgreSQL (server profile)** — take `scripts/ops-drills.sh postgres-backup forgex.dump`
  before an upgrade; restore into a fresh `postgres` volume with
  `scripts/ops-drills.sh postgres-restore forgex.dump`, then verify `/api/v1/system/health` and a
  sample generation before switching traffic. Requires a PostgreSQL/Docker host.
- **Docker clean install** — `scripts/ops-drills.sh docker-clean-install` builds and starts the
  default profile, waits for health, then exercise a sample generation and back up the
  `forgex-data` volume; restore that volume into a clean stack to verify recovery. Requires a
  Docker host.

Migrations refuse checksum mismatches and out-of-order pending versions, so a restored database
migrates forward cleanly or fails loudly — never silently diverges.

## 6. Observability

- health/readiness endpoints
- structured logs with trace IDs
- generation duration/failure metrics
- package import metrics
- build verification outcome metrics
- disk usage and retention warnings

Never include secrets in metrics labels or logs.
