#!/usr/bin/env bash
# Builds the files of a release for one operating system into dist/:
#   packaging/bundle.sh 1.2.0 linux-x64      (or linux-arm64, macos-arm64, macos-x64, or windows-x64 in Git Bash)
# Each writes the download with the server, the page and its own Java runtime. linux-x64 also writes what is the same for
# every system: the two JAR files, the page alone and the description of the API.
# Needs JDK 21 and Node.js 22.12 or newer.
set -euo pipefail

version="${1:?Which version? For example 1.2.0}"
platform="${2:?Which platform? linux-x64, linux-arm64, macos-arm64, macos-x64 or windows-x64}"
case "$platform $(uname -sm)" in
    linux-x64\ Linux\ x86_64 | linux-arm64\ Linux\ aarch64) ;;
    macos-x64\ Darwin\ x86_64 | macos-arm64\ Darwin\ arm64) ;;
    windows-x64\ MINGW*\ x86_64 | windows-x64\ MSYS*\ x86_64) ;;
    *)
        echo "$platform has to be built on that system, because the Java runtime is copied from here." >&2
        exit 1
        ;;
esac
cd "$(dirname "${BASH_SOURCE[0]}")/.."
jdk="${JAVA_HOME:+$JAVA_HOME/bin/}"
name="geosearch-$version-$platform"
bundle="dist/$name"
work="$(mktemp -d)"
server=
trap 'kill $server 2>/dev/null || true; rm -rf "$work"' EXIT

# The address of the API is only built into the page by those who host it elsewhere.
unset VITE_API_URL
# Without a built page Maven makes the server alone. The same server with the page added is the full one.
rm -rf dist frontend/dist
(cd backend && sh ./mvnw -B -ntp -q clean package -Dmaven.test.skip=true -Drevision="$version")
(cd frontend && npm ci --no-audit --no-fund && npm run build)
mkdir -p "$bundle/docs" "$work/page/BOOT-INF/classes"
cp backend/target/geosearch.jar "$bundle/"
cp -R frontend/dist "$work/page/BOOT-INF/classes/static"
"${jdk}jar" --update --file "$bundle/geosearch.jar" -C "$work/page" BOOT-INF

cp -R packaging/nginx backend/config backend/.env.example LICENSE NOTICE packaging/README.txt "$bundle/"
# By name: the import folder of a developer can hold data that must not be published.
mkdir "$bundle/import"
cp -R backend/import/.gitkeep backend/import/samples "$bundle/import/"
cp docs/GeoSearch-Documentation.pdf "$bundle/docs/"
"${jdk}jlink" --strip-debug --no-man-pages --no-header-files --compress=zip-6 \
    --add-modules "$(tr -d '\r\n' < packaging/java-modules.txt)" --output "$bundle/runtime"

# What /openapi of the server answers, in an order that only changes with the API.
write_openapi() {
    (cd "$work" && exec "${jdk}java" -jar "$OLDPWD/backend/target/geosearch.jar" \
        --server.address=127.0.0.1 --server.port=0 --geosearch.data-dir= --geosearch.dataset.import-path= \
        > server.log 2>&1) &
    server=$!
    for _ in $(seq 60); do
        port="$(sed -n 's/.*Tomcat started on port \([0-9]*\).*/\1/p' "$work/server.log")"
        [ -z "$port" ] || break
        sleep 1
    done
    node -e '
        const [url, file] = process.argv.slice(1)
        const sorted = object => Object.fromEntries(Object.entries(object).sort(([a], [b]) => (a < b ? -1 : 1)))
        fetch(url).then(response => response.json()).then(api => {
            api.paths = sorted(api.paths)
            api.components.schemas = sorted(api.components.schemas)
            require("fs").writeFileSync(file, JSON.stringify(api, null, 2) + "\n")
        })' "http://127.0.0.1:$port/openapi" dist/openapi.json
    kill "$server"
}

case "$platform" in
    windows-*)
        cp geosearch.cmd "$bundle/"
        cp -R packaging/service/windows "$bundle/service"
        "${jdk}jar" --create --no-manifest --file "dist/$name.zip" -C dist "$name"
        ;;
    *)
        cp geosearch.sh "$bundle/"
        cp -R packaging/service/unix "$bundle/service"
        chmod +x "$bundle/geosearch.sh" "$bundle/service/"*.sh
        # Without the extra files that the tar of macOS adds for its own attributes.
        COPYFILE_DISABLE=1 tar -czf "dist/$name.tar.gz" -C dist "$name"
        ;;
esac
if [ "$platform" = linux-x64 ]; then
    cp backend/target/geosearch.jar "dist/geosearch-server-$version.jar"
    cp "$bundle/geosearch.jar" "dist/geosearch-$version.jar"
    "${jdk}jar" --create --no-manifest --file "dist/geosearch-web-$version.zip" -C frontend/dist .
    write_openapi
fi
rm -rf "$bundle"
ls -l dist
