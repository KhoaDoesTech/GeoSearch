#!/usr/bin/env bash
# Prints the text of a release: packaging/release-notes.sh 1.2.0
set -euo pipefail
cd "$(dirname "$0")/.."

version="$1"
sed "s/…/$version/g" packaging/RELEASE_NOTES.md

# GitHub shows every line break of a release, so each entry becomes one line.
changes="$(awk -v version="$version" '/^## /{ found = $2 == version; next } found' CHANGELOG.md | sed -E ':a;N;$!ba;s/\n {2,}/ /g')"
[ -z "$changes" ] || printf '\n## What is new\n%s\n' "$changes"
