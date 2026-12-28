#!/usr/bin/env bash
# Builds GeoSearch from the source code and starts it, on Linux, macOS or Git Bash. Ctrl+C stops it.
#   ./start.sh                  without a database
#   ./start.sh --backend-only   the API without the web page, needs no Node.js
#   ./start.sh --database       with a PostgreSQL with sample places (needs Docker)
#   ./start.sh --backend-port 8081   instead of GEOSEARCH_PORT or 8080
# Needs Java 21 and Node.js 22.12 or newer.
# All settings are optional, they are read from backend/.env, see backend/.env.example.
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

fail() {
    echo "$1" >&2
    exit 1
}

# Java for Windows loses letters of a path that the language of the system does not have, such as those of Vietnamese.
java_can_read() {
    local code_page
    case "$(uname -s)" in
        MINGW* | MSYS* | CYGWIN*)
            code_page="$(MSYS_NO_PATHCONV=1 reg query 'HKLM\SYSTEM\CurrentControlSet\Control\Nls\CodePage' /v ACP \
                | grep -oE '[0-9]+')"
            # That is UTF-8, which has all letters.
            [ "$code_page" = 65001 ] || iconv -f UTF-8 -t "CP$code_page" <<< "$1" >/dev/null 2>&1
            ;;
    esac
}

backend_only=
database=
backend_port=
while [ $# -gt 0 ]; do
    case "$1" in
        --backend-only) backend_only=1 ;;
        --database) database=1 ;;
        --backend-port)
            [ -n "${2:-}" ] || fail "$1 needs a number."
            backend_port="$2"
            shift
            ;;
        *) fail "Unknown option $1. Use --backend-only, --database or --backend-port." ;;
    esac
    shift
done

java_can_read "$root" || fail "Java cannot run in $root. Move GeoSearch to a path with English letters only."

# As UTF-8 without a byte order mark. Windows also writes files with one, and in UTF-16.
as_utf8() {
    case "$(head -c 2 "$1" | od -An -tx1 | tr -d ' \n')" in
        fffe | feff) iconv -f UTF-16 -t UTF-8 "$1" ;;
        *) LC_ALL=C sed $'1s/^\xef\xbb\xbf//' "$1" ;;
    esac
}

# The settings of backend/.env for the variables that are not set yet. Read as text, not run as a script.
settings="$root/backend/.env"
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
    done < <(as_utf8 "$settings")
fi

backend_port="${backend_port:-${GEOSEARCH_PORT:-8080}}"
[[ "$backend_port" =~ ^[1-9][0-9]{0,4}$ ]] && [ "$backend_port" -le 65535 ] \
    || fail "The port must be a number from 1 to 65535, not $backend_port."
# Where the backend answers, which is not localhost when it only listens on another address.
host="${SERVER_ADDRESS:-}"
case "$host" in "" | 0.0.0.0 | ::) host=localhost ;; esac
case "$host" in *:*) backend="http://[$host]:$backend_port" ;; *) backend="http://$host:$backend_port" ;; esac
java="${JAVA_HOME:+$JAVA_HOME/bin/}java"

if [ -z "$backend_only" ]; then
    command -v node >/dev/null || fail "Node.js 22.12 or newer is needed. For the API alone: ./start.sh --backend-only"
    node -e 'const [major, minor] = process.versions.node.split(".").map(Number); process.exit(major > 22 || (major === 22 && minor >= 12) ? 0 : 1)' \
        || fail "Node.js 22.12 or newer is needed, found $(node --version)."
fi
"$java" --version >/dev/null 2>&1 || fail "Java 21 is needed. Install it or set JAVA_HOME."
version="$("$java" --version | head -n 1 | grep -oE '[0-9]+' | head -n 1)"
[ "$version" -ge 21 ] || fail "Java 21 or newer is needed, found $version. Set JAVA_HOME."
! (exec 3<>"/dev/tcp/$host/$backend_port") 2>/dev/null \
    || fail "Port $backend_port is in use. Stop the program that uses it, or choose another with --backend-port."

if [ -n "$database" ]; then
    command -v docker >/dev/null || fail "--database needs Docker."
    compose=(docker compose -f "$root/docker/docker-compose.yml" -f "$root/docker/docker-compose.dev.yml")
    "${compose[@]}" up -d --wait db
    echo "PostgreSQL keeps running after Ctrl+C. Stop it with: docker compose -p geosearch-dev --profile db down"
    # Also when backend/.env names another database, which must not be changed while trying the samples.
    address="$("${compose[@]}" port db 5432)"
    export GEOSEARCH_DATABASE_URL="postgresql://geosearch:geosearch@$address/geosearch"
fi

# The build of the backend puts the page into the jar.
if [ -z "$backend_only" ]; then
    echo "Building the web page..."
    installed="$root/frontend/node_modules/.package-lock.json"
    # Also after an update of the code that changed the dependencies.
    if [ ! -f "$installed" ] || [ "$root/frontend/package-lock.json" -nt "$installed" ]; then
        (cd "$root/frontend" && npm ci)
    fi
    (cd "$root/frontend" && npm run --silent build -- --logLevel warn) || fail "The web page did not build."
fi
echo "Building the backend..."
# The build tool is otherwise kept in the folder of the user, whose name can have such letters too.
if [ -z "${MAVEN_USER_HOME:-}" ] && ! java_can_read "$HOME"; then export MAVEN_USER_HOME="$root/backend/target/maven"; fi
(cd "$root/backend" && sh ./mvnw -B -ntp -q package -Dmaven.test.skip=true) || fail "The backend did not build."

server=
stop() {
    [ -n "$server" ] || return 0
    kill "$server" 2>/dev/null || true
    # Ctrl+C in Git Bash can leave Java running, which then does not end by a usual signal either.
    for _ in {1..20}; do
        kill -0 "$server" 2>/dev/null || break
        sleep 0.5
    done
    kill -9 "$server" 2>/dev/null || true
    wait
}
trap stop EXIT
trap 'exit 130' INT TERM

# A copy of the jar, not spring-boot:run: it runs at full speed, and building again does not break the running server.
cd "$root/backend"
cp target/geosearch.jar "target/geosearch-$backend_port.jar"
# The server names it in the command to stop it.
export GEOSEARCH_CLI_NAME=./geosearch.sh
# With --backend-only no page, one that was built before is in the jar.
"$java" -XX:MaxRAMPercentage=75 -XX:+UseStringDeduplication -XX:+ExitOnOutOfMemoryError \
    -jar "target/geosearch-$backend_port.jar" --server.port="$backend_port" \
    ${backend_only:+--spring.web.resources.add-mappings=false} &
server="$!"
started="${backend_only:+API}"

# Liveness: the server answers, also while a database is still being read. Without curl, which not every system has.
answers() {
    (exec 3<>"/dev/tcp/$host/$backend_port" \
        && printf 'GET /actuator/health/liveness HTTP/1.0\r\nHost: localhost\r\n\r\n' >&3 \
        && [[ "$(head -n 1 <&3)" == *" 200"* ]]) 2>/dev/null
}

# The server has it beside its log while it runs, and it is left behind by a crash.
process_file="$(dirname "${LOGGING_FILE_NAME:-logs/geosearch.log}")/geosearch-$backend_port.pid"
written=
ready=
while kill -0 "$server" 2>/dev/null; do
    [ ! -f "$process_file" ] || written=1
    if [ -z "$ready" ] && answers; then
        ready=1
        printf '\nReady. %s: %s, API docs: %s/scalar. Ctrl+C stops it.\n' "${started:-Web page}" "$backend" "$backend"
    fi
    sleep 1
done
# The command stop removes the file just after the end of the server.
sleep 1
if [ -n "$written" ] && [ ! -f "$process_file" ]; then
    echo "GeoSearch was stopped."
    exit 0
fi
fail "GeoSearch stopped. See the messages above, which are also in backend/logs."
