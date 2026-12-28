#!/bin/sh
# Starts GeoSearch, Ctrl+C stops it. With a command it runs that one: ./geosearch.sh help
# A download has its own Java. In the source code this uses the server that start.sh has built.
GEOSEARCH_CLI_DIR=$PWD
GEOSEARCH_CLI_NAME=./geosearch.sh
export GEOSEARCH_CLI_DIR GEOSEARCH_CLI_NAME
# Without a language, as in cron, Java cannot read names with accents.
case "${LC_ALL:-${LC_CTYPE:-$LANG}}" in
    "" | C | POSIX) export LC_ALL=C.UTF-8 ;;
esac
# Java for Windows loses such letters here.
case "$(uname -s)" in
    MINGW* | MSYS* | CYGWIN*)
        if printf '%s' "$*" | LC_ALL=C grep -q '[^ -~]'; then
            echo "Letters with accents do not reach Java from here. Use .\geosearch.cmd in PowerShell" >&2
            exit 1
        fi
        ;;
esac
# Settings, import and data are next to this file, which may be called through a link.
cd "$(dirname "$(readlink -f "$0")")" || exit 1
java=runtime/bin/java
jar=geosearch.jar
if [ ! -d runtime ]; then
    cd backend || exit 1
    java="${JAVA_HOME:+$JAVA_HOME/bin/}java"
    jar=target/geosearch.jar
    [ -f "$jar" ] || { echo "The server is not built yet. Run ./start.sh first" >&2; exit 1; }
elif ! "$java" -version 2>/dev/null; then
    echo "The Java of this download does not run here. Is it the one for this system? Linux needs glibc, so Alpine does" \
        "not work. Use Docker or the JAR file instead" >&2
    exit 1
fi
exec "$java" -XX:MaxRAMPercentage=75 -XX:+UseStringDeduplication -XX:+ExitOnOutOfMemoryError \
    -jar "$jar" "$@"
