# syntax=docker/dockerfile:1
# Two images from one server:
#   full     the API and the web page, the default. Run it in the folder docker with: docker compose up -d --build
#   server   the API alone, for your own interface: docker build --target server -t geosearch:server .

# The page and the JAR are the same for every processor, so they are built on the one of this machine.
FROM --platform=$BUILDPLATFORM node:26-alpine AS web
WORKDIR /web
COPY frontend/package.json frontend/package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci --no-audit --no-fund
COPY frontend/ ./
RUN npm run build

FROM --platform=$BUILDPLATFORM eclipse-temurin:21-jdk-alpine AS build-server
# Without one it is the version of pom.xml.
ARG VERSION=
WORKDIR /src/backend
COPY backend/mvnw backend/pom.xml ./
COPY backend/.mvn .mvn
COPY backend/src src
COPY backend/config config
# The libraries and the application go into separate layers, so that an update only ships the small one.
RUN --mount=type=cache,target=/root/.m2 \
    sh ./mvnw -B -ntp -q package -Dmaven.test.skip=true ${VERSION:+-Drevision="$VERSION"} \
    && cp target/geosearch.jar app.jar \
    && java -Djarmode=tools -jar app.jar extract --layers --destination /layers

FROM build-server AS build-full
# The server serves the built page from the same origin as the API.
COPY --from=web /web/dist /page/static
RUN jar --update --file /layers/application/app.jar -C /page static

# A Java runtime with only the modules the server and its libraries use.
FROM eclipse-temurin:21-jdk-alpine AS runtime
WORKDIR /build
COPY packaging/java-modules.txt ./
RUN jlink --strip-debug --no-man-pages --no-header-files --compress=zip-6 --output /java \
    --add-modules "$(tr -d '\r\n' < java-modules.txt)"

FROM alpine:3.25 AS base
RUN addgroup -S geosearch && adduser -S -G geosearch -H geosearch \
    && mkdir -p /app/data /app/drivers && chown geosearch:geosearch /app/data
COPY --from=runtime /java /opt/java
COPY LICENSE NOTICE /app/
# The commands, as in: docker compose exec app geosearch check. They use little memory, because the container belongs to
# the server that runs in it.
COPY --chmod=755 <<'EOF' /usr/local/bin/geosearch
#!/bin/sh
[ $# -gt 0 ] || set -- help
exec /opt/java/bin/java -XX:MaxRAMPercentage=25 -XX:+UseSerialGC \
    -cp "/app/app.jar:/app/lib/*:/app/drivers/*" com.geosearch.GeoSearchApplication "$@"
EOF
WORKDIR /app
USER geosearch
# JSON logs go to the console, not to files.
ENV SPRING_PROFILES_ACTIVE=prod \
    LOGGING_FILE_NAME="" \
    GEOSEARCH_DATA_DIR=/app/data
EXPOSE 8080
# A long start period, because loading a few hundred thousand saved places takes a minute or more.
HEALTHCHECK --interval=15s --timeout=3s --start-period=5m --retries=3 \
    CMD wget -q -O /dev/null http://127.0.0.1:8080/actuator/health/readiness || exit 1
# The heap may grow to 75% of the memory of the machine (JAVA_TOOL_OPTIONS=-Xmx... changes it), and running out of
# memory restarts the container instead of leaving a broken server. /app/drivers: JDBC drivers of other databases.
ENTRYPOINT ["/opt/java/bin/java", "-XX:MaxRAMPercentage=75", "-XX:+ExitOnOutOfMemoryError", \
    "-XX:+UseStringDeduplication", "-cp", "/app/app.jar:/app/lib/*:/app/drivers/*", \
    "com.geosearch.GeoSearchApplication"]

FROM base AS server
COPY --from=build-server /layers/dependencies/ /layers/snapshot-dependencies/ ./
COPY --from=build-server /layers/application/ ./

FROM base AS full
COPY --from=build-full /layers/dependencies/ /layers/snapshot-dependencies/ ./
COPY --from=build-full /layers/application/ ./
