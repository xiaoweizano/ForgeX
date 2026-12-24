#!/usr/bin/env bash
# ForgeX release-operation drill runbook (V3.3, ADR-047).
#
# These commands document and automate the host-only release drills from
# roadmap/RELEASE_PLAN.md. Docker and PostgreSQL drills require a capable host and are never
# claimed as executed by the build; run them on the deployment host and record the result.
#
# The SQLite rollback procedure itself is also covered by an automated test
# (MigrationRollbackDrillTest: V010 -> backup -> V011 -> restore -> re-apply).
set -euo pipefail

usage() {
  cat <<'EOF'
Usage: scripts/ops-drills.sh <command> [args]

Commands:
  sqlite-backup       <database-file> <backup-file>  Copy a stopped SQLite database file aside
  sqlite-restore      <backup-file> <database-file>  Restore a stopped SQLite database file
  postgres-backup     <backup-file>                  pg_dump the compose `postgres` service (custom format)
  postgres-restore    <backup-file>                  pg_restore into the compose `postgres` service
  docker-clean-install                              Build the default profile, start it, wait for health

Environment:
  FORGEX_PORT          Host port for the app container (default 8080).
  POSTGRES_USER/DB     Compose postgres database name/user (default forgex).
  COMPOSE_FILES        Passed to `docker compose` (default: repository root).
EOF
}

require_file() {
  if [[ ! -f "$1" ]]; then
    echo "error: file not found: $1" >&2
    exit 1
  fi
}

sqlite_backup() {
  require_file "$1"
  if [[ -e "$2" ]]; then
    echo "error: backup target already exists: $2" >&2
    exit 1
  fi
  cp -- "$1" "$2"
  echo "sqlite backup written: $2 (restore with: $0 sqlite-restore \"$2\" \"$1\")"
}

sqlite_restore() {
  require_file "$1"
  cp -- "$1" "$2"
  rm -f -- "$2-journal" "$2-wal" "$2-shm"
  echo "sqlite database restored: $2 (start the app and check /api/v1/system/health)"
}

postgres_backup() {
  docker compose --profile server exec -T postgres \
    pg_dump -U "${POSTGRES_USER:-forgex}" -d "${POSTGRES_DB:-forgex}" -Fc > "$1"
  echo "postgres backup written: $1"
}

postgres_restore() {
  require_file "$1"
  docker compose --profile server exec -T postgres \
    pg_restore --clean --if-exists -U "${POSTGRES_USER:-forgex}" -d "${POSTGRES_DB:-forgex}" < "$1"
  echo "postgres backup restored into the compose postgres service"
}

docker_clean_install() {
  local port="${FORGEX_PORT:-8080}"
  docker compose build
  docker compose up -d app
  for attempt in $(seq 1 60); do
    if curl -fsS "http://127.0.0.1:${port}/api/v1/system/health" > /dev/null; then
      echo "ForgeX is healthy on port ${port}; run a sample generation, then back up the forgex-data volume."
      return 0
    fi
    sleep 2
  done
  echo "error: ForgeX did not become healthy on port ${port}" >&2
  return 1
}

case "${1:-}" in
  sqlite-backup) sqlite_backup "${2:?database-file}" "${3:?backup-file}" ;;
  sqlite-restore) sqlite_restore "${2:?backup-file}" "${3:?database-file}" ;;
  postgres-backup) postgres_backup "${2:?backup-file}" ;;
  postgres-restore) postgres_restore "${2:?backup-file}" ;;
  docker-clean-install) docker_clean_install ;;
  -h|--help|help) usage ;;
  *) usage; exit 2 ;;
esac
