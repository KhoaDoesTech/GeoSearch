#!/usr/bin/env bash
# Starts the backend and the web page of GeoSearch together, on Linux, macOS or Git Bash. Ctrl+C stops both.
#   ./start.sh                  without a database
#   ./start.sh --backend-only   the API without the web page, needs no Node.js
#   ./start.sh --database       with a PostgreSQL with sample places, docker-compose.dev.yml (needs Docker)
# Ports: BACKEND_PORT (GEOSEARCH_PORT or 8080) and FRONTEND_PORT (5173). Needs Java 21 and Node.js 22.12 or newer.
# All settings are optional, they are read from backend/.env, see backend/.env.example.
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

fail() {
    echo "$1" >&2
    exit 1
}

backend_only=
database=
for option in "$@"; do
    case "$option" in
        --backend-only) backend_only=1 ;;
        --database) database=1 ;;
        *) fail "Unknown option $option. Use --backend-only or --database." ;;
    esac
done

# The settings of backend/.env, or else of .env, which was their place before, for the variables that are not set yet.
# Read as text, not run as a script.
settings="$root/backend/.env"
if [ ! -f "$settings" ]; then
    settings="$root/.env"
    export SPRING_CONFIG_IMPORT="${SPRING_CONFIG_IMPORT:-optional:file:../.env[.env]}"
fi
if [ -f "$settings" ]; then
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
    done < "$settings"
fi

backend_port="${BACKEND_PORT:-${GEOSEARCH_PORT:-8080}}"
frontend_port="${FRONTEND_PORT:-5173}"
java="${JAVA_HOME:+$JAVA_HOME/bin/}java"

if [ -z "$backend_only" ]; then
    command -v node >/dev/null || fail "Node.js 22.12 or newer is needed. For the API alone: ./start.sh --backend-only"
    node -e 'const [major, minor] = process.versions.node.split(".").map(Number); process.exit(major > 22 || (major === 22 && minor >= 12) ? 0 : 1)' \
        || fail "Node.js 22.12 or newer is needed, found $(node --version)."
fi
"$java" --version >/dev/null 2>&1 || fail "Java 21 is needed. Install it or set JAVA_HOME."
version="$("$java" --version | head -n 1 | grep -oE '[0-9]+' | head -n 1)"
[ "$version" -ge 21 ] || fail "Java 21 or newer is needed, found $version. Set JAVA_HOME."
ports=("$backend_port")
[ -n "$backend_only" ] || ports+=("$frontend_port")
for port in "${ports[@]}"; do
    ! (exec 3<>"/dev/tcp/localhost/$port") 2>/dev/null \
        || fail "Port $port is in use. Stop the program that uses it, or set BACKEND_PORT or FRONTEND_PORT."
done

if [ -n "$database" ]; then
    command -v docker >/dev/null || fail "--database needs Docker."
    export POSTGRES_PORT="${POSTGRES_PORT:-5432}"
    docker compose -f "$root/docker-compose.yml" -f "$root/docker-compose.dev.yml" up -d --wait db
    echo "PostgreSQL keeps running after Ctrl+C. Stop it with: docker compose -p geosearch-dev --profile db down"
    export GEOSEARCH_DATABASE_URL="${GEOSEARCH_DATABASE_URL:-postgresql://geosearch:geosearch@localhost:$POSTGRES_PORT/geosearch}"
fi

# Also after an update of the code that changed the dependencies.
installed="$root/frontend/node_modules/.package-lock.json"
if [ -z "$backend_only" ] && { [ ! -f "$installed" ] || [ "$root/frontend/package-lock.json" -nt "$installed" ]; }; then
    (cd "$root/frontend" && npm ci)
fi
echo "Building the backend..."
(cd "$root/backend" && sh ./mvnw -B -ntp -q package -Dmaven.test.skip=true)

processes=()
stop() {
    kill "${processes[@]}" 2>/dev/null || true
    # Ctrl+C in Git Bash can leave Java running, which then does not end by a usual signal either.
    for _ in {1..20}; do
        any_runs || break
        sleep 0.5
    done
    kill -9 "${processes[@]}" 2>/dev/null || true
    wait
}
any_runs() {
    for process in "${processes[@]}"; do
        ! kill -0 "$process" 2>/dev/null || return 0
    done
    return 1
}
trap stop EXIT
trap 'exit 130' INT TERM

# A copy of the jar, not spring-boot:run: it runs at full speed, and building again does not break the running server.
cp "$root/backend/target/geosearch.jar" "$root/backend/target/geosearch-$backend_port.jar"
# A page that was built before is in the jar.
(cd "$root/backend" && exec "$java" -XX:MaxRAMPercentage=75 -XX:+UseStringDeduplication -XX:+ExitOnOutOfMemoryError \
    -jar "target/geosearch-$backend_port.jar" --server.port="$backend_port" \
    ${backend_only:+--spring.web.resources.add-mappings=false}) &
processes+=("$!")
started="API: http://localhost:$backend_port"

# Liveness: the server answers, also while a database is still being read. Without curl, which not every system has.
answers() {
    (exec 3<>"/dev/tcp/localhost/$backend_port" \
        && printf 'GET /actuator/health/liveness HTTP/1.0\r\nHost: localhost\r\n\r\n' >&3 \
        && head -n 1 <&3 | grep -q ' 200') 2>/dev/null
}

all_run() {
    for process in "${processes[@]}"; do
        kill -0 "$process" 2>/dev/null || return 1
    done
}

ready=
while all_run; do
    if [ -z "$ready" ] && answers; then
        ready=1
        # Only now, so that nobody searches on the page before the server answers.
        if [ -z "$backend_only" ]; then
            (cd "$root/frontend" && GEOSEARCH_BACKEND_URL="http://localhost:$backend_port" \
                exec node node_modules/vite/bin/vite.js --port "$frontend_port" --strictPort) &
            processes+=("$!")
            started="Web page: http://localhost:$frontend_port"
        fi
        printf '\nReady. %s, API docs: http://localhost:%s/scalar. Ctrl+C stops it.\n' "$started" "$backend_port"
    fi
    sleep 1
done
fail "GeoSearch stopped. See the messages above, the backend also writes backend/logs."
