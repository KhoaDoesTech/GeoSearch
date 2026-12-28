#!/usr/bin/env bash
# Tries a download the way a new user does, on the system it is for:
#   packaging/smoke-test.sh dist/geosearch-1.2.0-linux-x64.tar.gz
# Unpacks it into a folder with a space in its name, starts it, loads the basic sample and searches it.
set -euo pipefail

archive="${1:?Which download? For example dist/geosearch-1.2.0-linux-x64.tar.gz}"
port="${2:-18080}"
work="$(mktemp -d)"
server=
trap '[ -z "$server" ] || kill "$server" 2>/dev/null || true; wait 2>/dev/null || true; rm -rf "$work"' EXIT

mkdir "$work/my files"
case "$archive" in
    *.zip) (cd "$work/my files" && "${JAVA_HOME:+$JAVA_HOME/bin/}jar" --extract --file "$OLDPWD/$archive") ;;
    *) tar -xzf "$archive" -C "$work/my files" ;;
esac
cd "$work/my files"/geosearch-*
# The names of users' files can have accents.
cp import/samples/places-basic.xlsx "../cửa hàng.xlsx"

export GEOSEARCH_PORT="$port" SERVER_ADDRESS=127.0.0.1 VIETMAP_API_KEY=
if [ -f geosearch.cmd ]; then
    # Without the script, which would stay in the way when only its Java is stopped.
    runtime/bin/java.exe -jar geosearch.jar > server.log 2>&1 &
    geosearch() { cmd //c '.\geosearch.cmd' "$@"; }
else
    ./geosearch.sh > server.log 2>&1 &
    geosearch() { ./geosearch.sh "$@"; }
fi
server=$!
for _ in $(seq 60); do
    ! curl -fs -o /dev/null "http://127.0.0.1:$port/actuator/health" || break
    kill -0 "$server" 2>/dev/null || break
    sleep 1
done

expect() {
    local wanted="$1" answer
    shift
    answer="$("$@")" || true
    if [[ "$answer" != *"$wanted"* ]]; then
        printf 'Expected "%s" from: %s\n%s\n--- server.log\n' "$wanted" "$*" "$answer" >&2
        cat server.log >&2
        exit 1
    fi
    echo "ok: $*"
}
expect '<div id="root">' curl -fsS "http://127.0.0.1:$port/"
expect '"openapi"' curl -fsS "http://127.0.0.1:$port/openapi"
expect 100 geosearch import "../cửa hàng.xlsx"
expect 'Nhà Thuốc' geosearch search nha thuoc
# Not the built-in ones.
expect 'synonyms.txt' grep 'Synonyms: [^t]' server.log
expect 100 geosearch status
expect 'was stopped' geosearch stop
! curl -fs -o /dev/null "http://127.0.0.1:$port/" || { echo "The server still runs" >&2; exit 1; }
