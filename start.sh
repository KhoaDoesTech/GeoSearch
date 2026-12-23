#!/usr/bin/env bash
# Starts the backend and the web page of GeoSearch together, on Linux, macOS or Git Bash. Ctrl+C stops both.
#   ./start.sh          without a database
#   ./start.sh --database   with a PostgreSQL with sample places, docker-compose.dev.yml (needs Docker)
# Ports: BACKEND_PORT (GEOSEARCH_PORT or 8080) and FRONTEND_PORT (5173). Needs Java 21 and Node.js 22.12 or newer.
# All settings are optional, they are read from .env, see .env.example.
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

fail() {
    echo "$1" >&2
    exit 1
}

if [ -f "$root/backend/.env" ]; then
    fail "The settings are now in the root of the project. Move them, then start again:
  mv '$root/backend/.env' '$root/.env'"
fi

# Settings of .env, for the variables that are not set yet. Read as text, not run as a script.
if [ -f "$root/.env" ]; then
    while IFS= read -r line || [ -n "$line" ]; do
        line="${line%$'\r'}"
        [[ "$line" =~ ^[[:space:]]*([A-Za-z_][A-Za-z0-9_]*)[[:space:]]*=[[:space:]]*(.*)$ ]] || continue
        name="${BASH_REMATCH[1]}"
        value="${BASH_REMATCH[2]%"${BASH_REMATCH[2]##*[![:space:]]}"}"
        if [[ "$value" =~ ^\"([^\"]*)\"([[:space:]]+#.*)?$ || "$value" =~ ^\'([^\']*)\'([[:space:]]+#.*)?$ ]]; then
            value="${BASH_REMATCH[1]}"
        else
            value=" $value"
            read -r value <<< "${value%%[[:space:]]#*}"
        fi
        if [ -n "$value" ] && [ -z "${!name:-}" ]; then
            export "$name=$value"
        fi
    done < "$root/.env"
fi

backend_port="${BACKEND_PORT:-${GEOSEARCH_PORT:-8080}}"
frontend_port="${FRONTEND_PORT:-5173}"
java="${JAVA_HOME:+$JAVA_HOME/bin/}java"

command -v node >/dev/null || fail "Node.js 22.12 or newer is needed."
node -e 'const [major, minor] = process.versions.node.split(".").map(Number); process.exit(major > 22 || (major === 22 && minor >= 12) ? 0 : 1)' \
    || fail "Node.js 22.12 or newer is needed, found $(node --version)."
"$java" --version >/dev/null 2>&1 || fail "Java 21 is needed. Install it or set JAVA_HOME."
version="$("$java" --version | head -n 1 | grep -oE '[0-9]+' | head -n 1)"
[ "$version" -ge 21 ] || fail "Java 21 or newer is needed, found $version. Set JAVA_HOME."
for port in "$backend_port" "$frontend_port"; do
    node -e 'require("net").connect(process.argv[1], "localhost").on("connect", () => process.exit(1)).on("error", () => {})' "$port" \
        || fail "Port $port is in use. Stop the program that uses it, or set BACKEND_PORT or FRONTEND_PORT."
done

if [ "${1:-}" = "--database" ]; then
    command -v docker >/dev/null || fail "--database needs Docker."
    export POSTGRES_PORT="${POSTGRES_PORT:-5432}"
    docker compose -f "$root/docker-compose.yml" -f "$root/docker-compose.dev.yml" up -d --wait db
    echo "PostgreSQL keeps running after Ctrl+C. Stop it with: docker compose -p geosearch-dev --profile db down"
    export GEOSEARCH_DATABASE_URL="${GEOSEARCH_DATABASE_URL:-postgresql://geosearch:geosearch@localhost:$POSTGRES_PORT/geosearch}"
fi

# Also after an update of the code that changed the dependencies.
installed="$root/frontend/node_modules/.package-lock.json"
if [ ! -f "$installed" ] || [ "$root/frontend/package-lock.json" -nt "$installed" ]; then
    (cd "$root/frontend" && npm ci)
fi
echo "Building the backend..."
(cd "$root/backend" && sh ./mvnw -B -ntp -q package -Dmaven.test.skip=true)

# The jar, not spring-boot:run: it runs at full speed and does not change while the code is edited.
(cd "$root/backend" && exec "$java" -XX:MaxRAMPercentage=75 -XX:+UseStringDeduplication -XX:+ExitOnOutOfMemoryError \
    -jar target/geosearch.jar \
    --server.port="$backend_port") &
backend=$!
(cd "$root/frontend" && GEOSEARCH_BACKEND_URL="http://localhost:$backend_port" \
    exec node node_modules/vite/bin/vite.js --port "$frontend_port" --strictPort) &
frontend=$!
trap 'kill "$backend" "$frontend" 2>/dev/null || true; wait' EXIT
trap 'exit 130' INT TERM

ready=
while kill -0 "$backend" 2>/dev/null && kill -0 "$frontend" 2>/dev/null; do
    # Liveness: the server answers, also while a database is still being read.
    if [ -z "$ready" ] && node -e 'fetch(process.argv[1]).then(({ ok }) => process.exit(ok ? 0 : 1), () => process.exit(1))' \
        "http://localhost:$backend_port/actuator/health/liveness"; then
        ready=1
        printf '\nReady. Web page: %s, API docs: %s. Ctrl+C stops both.\n' \
            "http://localhost:$frontend_port" "http://localhost:$backend_port/scalar"
    fi
    sleep 1
done
fail "The backend or the web page stopped. See the messages above, the backend also writes backend/logs."
