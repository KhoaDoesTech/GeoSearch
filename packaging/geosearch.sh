#!/bin/sh
# Starts GeoSearch with its own Java runtime, Ctrl+C stops it. With a command it runs that one: ./geosearch.sh help
GEOSEARCH_CLI_DIR=$PWD
export GEOSEARCH_CLI_DIR
# Without a language, as in cron, Java cannot read names with accents.
case "${LC_ALL:-${LC_CTYPE:-$LANG}}" in
    "" | C | POSIX) export LC_ALL=C.UTF-8 ;;
esac
# Settings, import and data are next to this file, which may be called through a link.
cd "$(dirname "$(readlink -f "$0")")" || exit 1
exec runtime/bin/java -XX:MaxRAMPercentage=75 -XX:+UseStringDeduplication -XX:+ExitOnOutOfMemoryError \
    -jar geosearch.jar "$@"
