#!/usr/bin/env bash
# Runs the browser E2E suite against a live stack. Requires Java 21, Maven deps and Edge.
# Usage: scripts/run-e2e.sh [path-to-forgex-jar]
set -euo pipefail

JAR="${1:-backend/forge-app/target/forge-app-0.1.0-SNAPSHOT.jar}"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"

if [ ! -f "$JAR" ]; then
  echo "jar not found: $JAR — build it first (mvnw -pl forge-app -am package)" >&2
  exit 2
fi

# Windows JVMs cannot resolve MSYS /tmp paths; use a native temp directory when running under Git Bash.
DATA_DIR="$(mktemp -d)"
case "$(uname -s)" in
  MINGW*|MSYS*|CYGWIN*)
    DATA_DIR="$(cygpath -m "$(mktemp -d)")"
    ;;
esac
JAVA_BIN="${JAVA_HOME:-}/bin/java"
[ -x "$JAVA_BIN" ] || JAVA_BIN=java

cleanup() {
  [ -n "${APP_PID:-}" ] && kill "$APP_PID" 2>/dev/null || true
  [ -n "${WEB_PID:-}" ] && kill "$WEB_PID" 2>/dev/null || true
}
trap cleanup EXIT

echo "== starting backend on 8080 (data: $DATA_DIR)"
"$JAVA_BIN" -jar "$JAR" \
  --forgex.storage.root="$DATA_DIR" \
  --spring.datasource.url="jdbc:sqlite:$DATA_DIR/forgex.db?busy_timeout=5000&foreign_keys=true" \
  > "$DATA_DIR/backend.log" 2>&1 &
APP_PID=$!

for _ in $(seq 1 40); do
  curl -s --noproxy '*' http://localhost:8080/api/v1/system/health | grep -q '"UP"' && break
  sleep 1
done

echo "== starting frontend dev server on 5173"
cd "$ROOT/frontend"
npx vite --port 5173 --host 127.0.0.1 > "$DATA_DIR/vite.log" 2>&1 &
WEB_PID=$!
for _ in $(seq 1 30); do
  curl -s --noproxy '*' -o /dev/null http://127.0.0.1:5173/create && break
  sleep 1
done

echo "== running playwright"
./node_modules/.bin/playwright test
