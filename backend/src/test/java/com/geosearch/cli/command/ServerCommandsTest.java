package com.geosearch.cli.command;

import static org.assertj.core.api.Assertions.assertThat;

import com.geosearch.cli.command.CommandRunner.Output;
import com.geosearch.dataset.service.DatasetService;
import com.geosearch.support.AdminKeyHeader;
import jakarta.servlet.MultipartConfigElement;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.bean.override.convention.TestBean;

/** The commands that need a server, against a real one. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
        "geosearch.api.changes-per-minute=0"})
class ServerCommandsTest {

    private static final long MAX_UPLOAD = 20 << 10;
    @TestBean
    private MultipartConfigElement uploads;

    private static MultipartConfigElement uploads() {
        return new MultipartConfigElement(System.getProperty("java.io.tmpdir"), MAX_UPLOAD, MAX_UPLOAD, 0);
    }

    private static final String START = """
            Id,Name,Point,Address
            old,Phở Cũ,"10.7,106.7",1 Lê Lợi
            a/ạ 1,Bún Bò,"10.8,106.8",2 Lê Lợi
            """;

    @LocalServerPort
    private int port;
    @Autowired
    private DatasetService dataset;
    @TempDir
    private Path folder;
    private CommandRunner geosearch;
    private String url;

    @BeforeEach
    void start() throws IOException {
        dataset.replace(Files.writeString(folder.resolve("start.tmp"), START), true);
        geosearch = new CommandRunner(folder, Map.of("GEOSEARCH_ADMIN_KEY", AdminKeyHeader.KEY));
        url = "--url=http://localhost:" + port;
    }

    @Test
    void importsFilesAndListsSkippedRows() throws IOException {
        write("new.csv", "Id,Name,Point\nn1,New,\"10.7,106.7\"\nold,Phở Mới,\"10.7,106.7\"\n,Nameless,\"1,1\"\n");
        write("more.json", "[{\"Id\":\"n2\",\"Name\":\"More\",\"Point\":\"10,106\"}]");

        Output result = geosearch.run("import", url, "new.csv", "more.json");

        assertThat(result.out()).isEqualTo("""
                new.csv: added 1, replaced 1, removed 0, skipped 1
                  Row 4: Id is empty
                more.json: added 1, replaced 0, removed 0, skipped 0
                Rows that are searched now: 4
                """);
        assertThat(result.err()).isEmpty();
        assertThat(result.exitCode()).isZero();
    }

    @Test
    void aRefusedFileDoesNotStopTheOthers() throws IOException {
        write("wrong.csv", "A,B\n1,2\n");
        write("huge.csv", "x".repeat(21 * 1024));
        write("good.csv", "Id,Name,Point\nn1,New,\"10.7,106.7\"\n");

        Output result = geosearch.run("import", url, "wrong.csv", "huge.csv", "good.csv");

        assertThat(result.err()).contains("wrong.csv: The columns Id, Name and Point are required",
                "huge.csv: The file has 21 KB, the server takes 20 KB");
        assertThat(result.out()).startsWith("good.csv: added 1");
        assertThat(result.exitCode()).isEqualTo(1);
    }

    @Test
    void replacesAllPlacesWithOneFileOnly() throws IOException {
        write("all.csv", "Id,Name,Point\nn1,New,\"10.7,106.7\"\n");
        write("other.csv", "Id,Name,Point\nn2,Other,\"10.7,106.7\"\n");

        Output refused = geosearch.run("import", url, "--replace", "all.csv", "other.csv");
        assertThat(refused.exitCode()).isEqualTo(2);
        assertThat(refused.err()).contains("--replace takes one file");
        assertThat(dataset.status().places()).isEqualTo(2);
        assertThat(geosearch.run("import", url, "--delete-missing", "all.csv").exitCode()).isEqualTo(2);

        Output replaced = geosearch.run("import", url, "--replace", "all.csv");
        assertThat(replaced.out()).contains("added 1, replaced 0, removed 2", "searched now: 1");
    }

    @Test
    void sendsNothingWhenAFileIsMissing() throws IOException {
        write("good.csv", "Id,Name,Point\nn1,New,\"10.7,106.7\"\n");

        Output result = geosearch.run("import", url, "good.csv", "gone.csv");

        assertThat(result.err()).isEqualTo("gone.csv does not exist\n");
        assertThat(result.exitCode()).isEqualTo(1);
        assertThat(dataset.status().places()).isEqualTo(2);
    }

    @Test
    void deletesIdsWithAnyCharacters() {
        assertThat(geosearch.run("delete", url, "a/ạ 1", "unknown").out())
                .isEqualTo("Deleted rows: 1\nRows that are searched now: 1\n");

        Output again = geosearch.run("delete", url, "a/ạ 1");
        assertThat(again.err()).isEqualTo("There is no place with this id\n");
        assertThat(again.exitCode()).isEqualTo(1);
        assertThat(geosearch.run("delete", url, "--", "-15").exitCode()).isEqualTo(1);
    }

    @Test
    void deletesAllPlacesOnlyWithAYes() {
        Output asked = geosearch.run("delete", url, "--all");
        assertThat(asked.err()).contains("all places of the server (rows that are searched now: 2)", "Add --yes");
        assertThat(asked.exitCode()).isEqualTo(2);
        assertThat(geosearch.run("delete", url).exitCode()).isEqualTo(2);
        assertThat(geosearch.run("delete", url, "--all", "--yes", "old").exitCode()).isEqualTo(2);

        Output deleted = geosearch.run("delete", url, "--all", "--yes");
        assertThat(deleted.out()).isEqualTo("Deleted rows: 2\nRows that are searched now: 0\n");
        assertThat(deleted.err()).isEmpty();
        assertThat(deleted.exitCode()).isZero();
    }

    @Test
    void deletesManyIdsInRequestsThatServersTake() {
        String[] ids = IntStream.range(0, 2_000).mapToObj(i -> "place-" + i).toArray(String[]::new);

        List<List<String>> parts = DeleteCommand.parts(List.of(ids));

        assertThat(parts).hasSizeGreaterThan(5).allSatisfy(part -> assertThat(part).hasSizeLessThan(400));
        assertThat(parts.stream().flatMap(List::stream)).containsExactly(ids);
    }

    @Test
    void searchesTheWordsAsOneText() {
        Output result = geosearch.run("search", url, "bun", "bo", "--sources", "dataset", "--limit", "1");

        assertThat(result.out().lines().toList().get(1)).matches("1  a/ạ 1  Bún Bò +2 Lê Lợi.*");
        assertThat(result.exitCode()).isZero();
        assertThat(geosearch.run("search", url, "zzzz", "--sources", "dataset").out()).isEqualTo("Nothing was found\n");
        assertThat(geosearch.run("search", url, "bun", "--focus", "here").err()).contains("focus");
        assertThat(geosearch.run("search", url, "bun", "--limit", "many").exitCode()).isEqualTo(2);
    }

    @Test
    void showsTheStatus() {
        Output result = geosearch.run("status", url);

        assertThat(result.out()).contains("at http://localhost:" + port, "Rows ", "memory only", "off, no key",
                "needed for changes", "20 KB");
        assertThat(result.exitCode()).isZero();
    }

    @Test
    void printsTheJsonOfTheServerForPrograms() throws IOException {
        write("wrong.csv", "A,B\n1,2\n");
        assertThat(geosearch.run("status", url, "--json").out()).startsWith("{\"places\":2,").endsWith("}\n");
        assertThat(geosearch.run("delete", url, "--json", "old").out()).contains("\"removed\":1").hasLineCount(1);

        Output error = geosearch.run("import", url, "--json", "wrong.csv");
        assertThat(error.out()).contains("\"code\":\"INVALID_DATA\"").hasLineCount(1);
        assertThat(error.err()).contains("The columns Id, Name and Point are required");
        assertThat(error.exitCode()).isEqualTo(1);
    }

    @Test
    void saysWhatIsMissingForASync() {
        Output result = geosearch.run("sync", url);

        assertThat(result.err()).contains("No import folder or database is configured");
        assertThat(result.exitCode()).isEqualTo(1);
    }

    @Test
    void takesTheAddressOfTheApiAndExplainsAWrongPath() {
        assertThat(geosearch.run("status", url + "/api/v1/").exitCode()).isZero();
        assertThat(geosearch.run("status", url + "/du-lieu").err()).contains("Is --url the address of the server");
    }

    @Test
    void neverShowsTheKeyThatIsRefused() {
        for (String key : List.of("wrong-key", "schlüssel\u0001", "wrong-key-${NAME}", "")) {
            Output result = new CommandRunner(folder, Map.of("GEOSEARCH_ADMIN_KEY", key)).run("delete", url, "old");

            assertThat(result.exitCode()).isEqualTo(1);
            assertThat(result.err()).contains("GEOSEARCH_ADMIN_KEY");
            assertThat(result.all()).doesNotContain("wrong-key", "schl");
        }
    }

    private void write(String name, String content) throws IOException {
        Files.writeString(folder.resolve(name), content);
    }
}
