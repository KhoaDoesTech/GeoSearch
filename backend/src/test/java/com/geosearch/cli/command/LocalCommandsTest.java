package com.geosearch.cli.command;

import static org.assertj.core.api.Assertions.assertThat;

import com.geosearch.cli.command.CommandRunner.Output;
import com.geosearch.support.VietmapStub;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The commands that need no server: check, validate, help and version. */
class LocalCommandsTest {

    private static final String KEY = "a-secret-admin-key-0123";

    @TempDir
    private Path folder;

    @Test
    void everythingIsFine() throws IOException {
        write("import/a.csv", "Id,Name,Point\n1,A,\"10.7,106.7\"\n");
        write("data/places.json", "[{\"Id\":\"2\",\"Name\":\"B\",\"Point\":\"10,106\"}]");

        Output result = check(Map.of("GEOSEARCH_IMPORT_PATH", path("import"), "GEOSEARCH_DATA_DIR", path("data"),
                "GEOSEARCH_ADMIN_KEY", KEY, "VIETMAP_API_KEY", "secret-vietmap-key"));

        assertThat(result.out()).contains("a.csv, rows: 1", "places.json, rows: 1", "Enough for the data, rows: 2",
                "Changes need the admin key", "Everything is fine");
        assertThat(result.all()).doesNotContain(KEY, "secret-vietmap-key");
        assertThat(result.exitCode()).isZero();
        assertThat(folder.resolve("data")).isDirectoryNotContaining("glob:**geosearch-check*");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            GEOSEARCH_PORT                    | 80x          | GEOSEARCH_PORT: must be a whole number
            GEOSEARCH_PORT                    | 70000        | 70000 is no port
            SERVER_ADDRESS                    | not.a.host.x | SERVER_ADDRESS: must be an IP address of this machine
            SERVER_FORWARD_HEADERS_STRATEGY   | nginx        | SERVER_FORWARD_HEADERS_STRATEGY: must be native or
            GEOSEARCH_WEB_ENABLED             | perhaps      | GEOSEARCH_WEB_ENABLED: must be true or false
            GEOSEARCH_API_DOCS                | 2            | GEOSEARCH_API_DOCS: must be true or false
            GEOSEARCH_MAX_UPLOAD_SIZE         | big          | GEOSEARCH_MAX_UPLOAD_SIZE: must be a size such as 50MB
            GEOSEARCH_MAX_UPLOAD_SIZE         | 3GB          | GEOSEARCH_MAX_UPLOAD_SIZE: must be from 1KB to
            GEOSEARCH_MAX_UPLOAD_SIZE         | 100          | written with its unit as in 50MB
            GEOSEARCH_VIETMAP_TIMEOUT         | soon         | GEOSEARCH_VIETMAP_TIMEOUT: must be a time such as 3s
            GEOSEARCH_VIETMAP_TIMEOUT         | 3            | GEOSEARCH_VIETMAP_TIMEOUT: must be at least 100ms
            GEOSEARCH_VIETMAP_TIMEOUT         | -3s          | GEOSEARCH_VIETMAP_TIMEOUT: must be at least 100ms
            GEOSEARCH_VIETMAP_BASE_URL        | maps         | GEOSEARCH_VIETMAP_BASE_URL is no web address
            GEOSEARCH_WEIGHTS_TEXT            | a lot        | GEOSEARCH_WEIGHTS_TEXT: must be a number
            GEOSEARCH_WEIGHTS_TEXT            | -1           | GEOSEARCH_WEIGHTS_TEXT: Every weight must be
            GEOSEARCH_API_REQUESTS_PER_MINUTE | -5           | must be greater than or equal to 0
            GEOSEARCH_ALLOWED_ORIGINS         | example.com  | GEOSEARCH_ALLOWED_ORIGINS: example.com is no origin
            GEOSEARCH_DATABASE_URL            | mysql://a:hidden@b/c | The database URL must start with
            """)
    void namesTheVariableOfAWrongValue(String name, String value, String message) {
        Output result = check(Map.of(name, value));

        assertThat(result.out()).contains("PROBLEM", message).doesNotContain("hidden");
        assertThat(result.exitCode()).isEqualTo(1);
    }

    @Test
    void tellsWhatTheRunningServerCouldNotRead() throws IOException {
        byte[] status = """
                {"places": 1, "storage": "server", "has_source": true, "sync_error": "places.xlsx: Not enough memory"}
                """.getBytes(StandardCharsets.UTF_8);
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/api/v1/dataset", exchange -> {
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, status.length);
            exchange.getResponseBody().write(status);
            exchange.close();
        });
        server.start();
        try {
            Output result = check(Map.of("GEOSEARCH_PORT", String.valueOf(server.getAddress().getPort())));

            assertThat(result.out()).contains("GeoSearch is running", "PROBLEM", "places.xlsx: Not enough memory",
                    "Stop the server, correct this");
            assertThat(result.exitCode()).isEqualTo(1);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void thePagesOfAnAppCanHaveTheirOwnScheme() {
        assertThat(check(Map.of("GEOSEARCH_ALLOWED_ORIGINS", "capacitor://localhost,https://app.example.com")).out())
                .doesNotContain("is no origin");
    }

    @Test
    void aProblemOfTwoPropertiesIsListedOnce() {
        assertThat(check(Map.of("GEOSEARCH_MAX_UPLOAD_SIZE", "big")).out())
                .containsOnlyOnce("GEOSEARCH_MAX_UPLOAD_SIZE: must be");
    }

    @Test
    void aFolderThatCannotExistIsAProblem() {
        assertThat(check(Map.of("GEOSEARCH_DATA_DIR", "a\0b")).out())
                .contains("PROBLEM", "GEOSEARCH_DATA_DIR: This is no path");
        assertThat(check(Map.of("GEOSEARCH_IMPORT_PATH", "a\0b")).out())
                .contains("PROBLEM", "GEOSEARCH_IMPORT_PATH cannot be read");
    }

    @Test
    void findsAllWrongValuesAtOnce() {
        assertThat(check(Map.of("GEOSEARCH_WEIGHTS_TEXT", "x", "GEOSEARCH_WEIGHTS_REGION", "y",
                "GEOSEARCH_API_CHANGES_PER_MINUTE", "z")).out()).contains("Problems: 3");
    }

    @Test
    void warnsAboutUnknownNamesAndOpenAccess() {
        Output result = check(Map.of("GEOSEARCH_DATABSE_URL", "x", "GEOSEARCH_RESULTS_MAXLIMIT", "100",
                "GEOSEARCH_VERSION", "1.0.0", "GEOSEARCH_CLI_DIR", "x",
                "GEOSEARCH_ALLOWED_ORIGINS", "https://app.example.com"));

        assertThat(result.out()).contains("GEOSEARCH_DATABSE_URL is no setting", "Did you mean GEOSEARCH_DATABASE_URL?",
                "everyone who reaches the server can change its data", "can change the data without a key")
                .doesNotContain("MAXLIMIT", "GEOSEARCH_VERSION", "GEOSEARCH_CLI_DIR");
        assertThat(result.exitCode()).as("only warnings").isZero();
        assertThat(check(Map.of("GEOSEARCH_ADMIN_KEY", "abc")).out()).contains("The admin key is short");
        assertThat(check(Map.of("SERVER_ADDRESS", "127.0.0.1")).out()).contains("Only this machine reaches the server");
    }

    @Test
    void anEmptyVariableCountsAsNotSet() {
        Output result = check(Map.of("GEOSEARCH_ADMIN_KEY", "", "GEOSEARCH_WEB_ENABLED", "", "SERVER_ADDRESS", ""));

        assertThat(result.out()).contains("No admin key").doesNotContain("PROBLEM");
    }

    @Test
    @Timeout(30)
    void saysThatThePortIsUsedByAnotherProgram() throws IOException {
        // It accepts connections and never answers.
        try (ServerSocket other = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            Output result = check(Map.of("SERVER_ADDRESS", "127.0.0.1", "GEOSEARCH_PORT", "" + other.getLocalPort()));

            assertThat(result.out()).contains("The server cannot listen on " + other.getLocalPort());
            assertThat(result.exitCode()).isEqualTo(1);
        }
    }

    @Test
    void checksEveryImportFile() throws IOException {
        write("import/1.csv", "Id,Name,Point\na,A,\"10.7,106.7\"\nb,B,\"0,0,0\"\n");
        write("import/2.csv", "Id,Name,Point\na,A,\"10.7,106.7\"\n");
        write("import/3.csv", "Name\nx\n");
        write("import/old.xls", "x");

        Output result = check(Map.of("GEOSEARCH_IMPORT_PATH", path("import")));

        assertThat(result.out()).contains("1.csv, rows: 1, not usable: 1", "Row 3, 1.csv: Point is not",
                "1 id is in more than one file, such as a", "PROBLEM  Import     3.csv: The columns Id",
                "Not read: old.xls");
        assertThat(check(Map.of("GEOSEARCH_IMPORT_PATH", path("gone"))).out()).contains("There is no folder");
        assertThat(check(Map.of("GEOSEARCH_IMPORT_PATH", path("gone.csv"))).out())
                .contains("PROBLEM  Import     The file gone.csv does not exist");
    }

    @Test
    void findsDamagedSavedPlacesAndLeavesThemAlone() throws IOException {
        write("data/places.json", "[{\"Id\":");

        Output result = check(Map.of("GEOSEARCH_DATA_DIR", path("data")));

        assertThat(result.out()).contains("places.json is damaged");
        assertThat(result.exitCode()).isEqualTo(1);
        try (var files = Files.list(folder.resolve("data"))) {
            assertThat(files).hasSize(1);
        }
        write("file", "x");
        assertThat(check(Map.of("GEOSEARCH_DATA_DIR", path("file/data"))).out()).contains("The server cannot write to");
    }

    @Test
    void readsTheDatabase() throws SQLException, IOException {
        String url = "jdbc:h2:mem:cli;DB_CLOSE_DELAY=-1";
        try (Connection connection = DriverManager.getConnection(url)) {
            connection.createStatement().execute("""
                    CREATE TABLE places (id VARCHAR, name VARCHAR, lat DOUBLE, lng DOUBLE);
                    INSERT INTO places VALUES ('1', 'A', 10, 106), ('2', '', 10, 106);
                    """);
        }

        assertThat(check(Map.of("GEOSEARCH_DATABASE_URL", url)).out())
                .contains("Table places, rows: 1, not usable: 1", "Changes are written to it")
                .doesNotContain("places.json");
        write("data/places.json", "[]");
        assertThat(check(Map.of("GEOSEARCH_DATABASE_URL", url, "GEOSEARCH_DATA_DIR", path("data"))).out())
                .contains("places.json is not read, because there is a database");
        assertThat(check(Map.of("GEOSEARCH_DATABASE_URL", "jdbc:h2:mem:empty")).out())
                .contains("PROBLEM  Database").doesNotContain("server log");
        assertThat(check(Map.of("GEOSEARCH_DATABASE_URL", "postgresql://me:hidden@localhost:1/x")).out())
                .contains("The database cannot be reached").doesNotContain("hidden", "postgresql://");
    }

    @Test
    void asksVietmapOnlyWhenToldTo() throws IOException {
        try (VietmapStub vietmap = VietmapStub.ok("[]")) {
            Map<String, String> settings = Map.of("VIETMAP_API_KEY", "secret-vietmap-key",
                    "GEOSEARCH_VIETMAP_BASE_URL", vietmap.vietmap("x").baseUrl());

            assertThat(check(settings).out()).contains("The key is set");
            assertThat(vietmap.requests()).isEmpty();
            assertThat(new CommandRunner(folder, settings).run("check", "--vietmap").out()).contains("The key works");
            assertThat(vietmap.requests()).hasSize(1);
        }
    }

    @Test
    void validatesFilesAsTheServerReadsThem() throws IOException {
        StringBuilder rows = new StringBuilder("Mã,Tên,Tọa độ,Phone\na,A,\"10.7,106.7\",1\na,Same,\"10.7,106.7\",1\n");
        rows.repeat(",Nameless,\"1,1\",\n", 25);
        write("a.csv", rows.toString());
        write("b.csv", "Id,Name,Address,Lat,Lng\na,A,1 Lê Lợi,10,106\n");
        write("empty.csv", "");
        CommandRunner geosearch = new CommandRunner(folder, Map.of("GEOSEARCH_MAX_UPLOAD_SIZE", "100B"));

        Output result = geosearch.run("validate", "a.csv", "b.csv", "empty.csv");

        assertThat(result.out()).contains("a.csv: 2 of 27 rows can be used, with 1 different ids",
                "Columns read:  Mã (id), Tên (name), Tọa độ (point)", "Columns kept:  Phone",
                "There is no column Address", "Row 4: Id is empty", "... and 5 more", "too large to be sent",
                "b.csv: 1 of 1 rows", "empty.csv: cannot be used. The file is empty", "1 id is in more than one file");
        assertThat(result.exitCode()).isEqualTo(1);
        assertThat(geosearch.run("validate", "--all", "a.csv").out()).contains("Row 28: ").doesNotContain("... and");
        assertThat(geosearch.run("validate", "b.csv").exitCode()).isZero();
    }

    @Test
    void helpsWithEveryCommand() {
        CommandRunner geosearch = new CommandRunner(folder, Map.of());
        assertThat(geosearch.run("--version").out()).startsWith("GeoSearch ");
        assertThat(geosearch.run("version").out()).isEqualTo(geosearch.run("--version").out());

        Output help = geosearch.run("help");
        assertThat(help.exitCode()).isZero();
        for (String command : List.of("check", "validate", "import", "delete", "sync", "status", "search")) {
            assertThat(help.out()).contains("  " + command);
            assertThat(geosearch.run("help", command).out())
                    .contains("Usage: geosearch " + command, "Exit codes:")
                    .isEqualTo(geosearch.run(command, "--help").out());
        }
    }

    @Test
    void explainsWrongUsage() {
        CommandRunner geosearch = new CommandRunner(folder, Map.of());

        Output typo = geosearch.run("statsu");
        assertThat(typo.err()).contains("Did you mean: geosearch status", "Try: geosearch --help");
        assertThat(typo.exitCode()).isEqualTo(2);
        assertThat(geosearch.run("import").exitCode()).isEqualTo(2);
        for (String url : List.of("localhost:8080", "ftp://x", "http://", "http://user:pw@x", "http://x?y", "ht tp")) {
            Output result = geosearch.run("status", "--url", url);
            assertThat(result.err()).as(url).contains("--url needs an address such as");
            assertThat(result.exitCode()).isEqualTo(2);
        }
    }

    private Output check(Map<String, String> variables) {
        return new CommandRunner(folder, variables).run("check");
    }

    private String path(String name) {
        return folder.resolve(name).toString();
    }

    private void write(String name, String content) throws IOException {
        Path file = folder.resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }
}
