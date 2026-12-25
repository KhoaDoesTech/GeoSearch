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
# Settings, import and data are next to this file, which may be called through a link.
cd "$(dirname "$(readlink -f "$0")")" || exit 1
java=runtime/bin/java
jar=geosearch.jar
if [ ! -d runtime ]; then
    cd backend || exit 1
    java="${JAVA_HOME:+$JAVA_HOME/bin/}java"
    jar=target/geosearch.jar
    # Without backend/.env, the .env of the main folder is read.
    if [ ! -f .env ] && [ -f ../.env ]; then
        export SPRING_CONFIG_IMPORT="optional:file:../.env[.env]"
    fi
    [ -f "$jar" ] || { echo "The server is not built yet. Run ./start.sh first" >&2; exit 1; }
fi
exec "$java" -XX:MaxRAMPercentage=75 -XX:+UseStringDeduplication -XX:+ExitOnOutOfMemoryError \
    -jar "$jar" "$@"
