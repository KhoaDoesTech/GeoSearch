package com.geosearch.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What geosearch.cmd and geosearch.sh hand over, and the whole program in a process of its own. */
class CommandLineToolTest {

    private static final String KEY = "a-secret-admin-key-0123";

    @TempDir
    private Path folder;

    private record Finished(int exitCode, String out, String err) {
    }

    @Test
    void takesTheArgumentsOfTheWindowsScript() {
        assertThat(typed("delete \"Quán/ạ 1\"  100%!x \"a&b\" --url=http://localhost:1"))
                .containsExactly("delete", "Quán/ạ 1", "100%!x", "a&b", "--url=http://localhost:1");
        assertThat(typed("import \"C:\\my data\\\" --url=\"x y\" \"\""))
                .containsExactly("import", "C:\\my data\\", "--url=x y", "");
        assertThat(CommandLineTool.arguments(new String[] {"status"}, Map.of())).containsExactly("status");
    }

    @Test
    void onlyOptionsStartTheServer() {
        assertThat(CommandLineTool.isCommand(new String[] {})).isFalse();
        assertThat(CommandLineTool.isCommand(new String[] {"--server.port=9000"})).isFalse();
        for (String argument : List.of("check", "unknown", "", "-h", "--help", "-V", "--version")) {
            assertThat(CommandLineTool.isCommand(new String[] {argument})).as(argument).isTrue();
        }
    }

    @Test
    void checksTheEnvFileOfTheFolder() throws Exception {
        Files.writeString(folder.resolve(".env"), """
                # comment
                GEOSEARCH_ADMIN_KEY='%s'
                GEOSEARCH_PROT=9000
                export GEOSEARCH_API_DOCS=false
                GEOSEARCH_PORT=0
                GEOSEARCH_WEB_ENABLED=maybe
                VIETMAP_API_KEY=secret-vietmap-key
                GEOSEARCH_DATABASE_URL=
                """.formatted(KEY));

        Finished check = run("check");

        assertThat(check.out())
                .contains("5 settings in " + folder.toRealPath().resolve(".env"), "Not read in .env: line 4", "GEOSEARCH_PROT is no setting",
                        "Did you mean GEOSEARCH_PORT?", "GEOSEARCH_WEB_ENABLED: must be true or false",
                        "Changes need the admin key", "The key is set")
                .doesNotContain("line 4,", KEY, "secret-vietmap-key", "DEBUG", "\u001b");
        assertThat(check.exitCode()).isEqualTo(1);
        assertThat(folder.resolve("logs")).as("nothing is written").doesNotExist();
    }

    @Test
    void printsUtf8ToOtherPrograms() throws Exception {
        Files.writeString(folder.resolve("a.csv"), "Mã,Tên,Tọa độ\n1,Phở,\"10.7,106.7\"\n");

        Finished validate = run("validate", "a.csv");

        assertThat(validate.out()).contains("Mã (id), Tên (name), Tọa độ (point)");
        assertThat(validate.err()).isEmpty();
        assertThat(validate.exitCode()).isZero();
    }

    @Test
    void showsCommandsAsTheUserCallsThem() throws Exception {
        assertThat(run("help", "delete").out()).contains("geosearch delete --all --yes", "Usage: geosearch delete");
        assertThat(run(Map.of("GEOSEARCH_CLI_NAME", ".\\geosearch.cmd"), "help", "delete").out())
                .contains(".\\geosearch.cmd delete --all --yes", "Usage: .\\geosearch.cmd delete",
                        "  .\\geosearch.cmd sync")
                .doesNotContain(" geosearch ");
    }

    private static String[] typed(String line) {
        return CommandLineTool.arguments(new String[] {"lost"}, Map.of("GEOSEARCH_CLI_ARGS", line));
    }

    private Finished run(String... args) throws IOException, InterruptedException {
        return run(Map.of(), args);
    }

    private Finished run(Map<String, String> variables, String... args) throws IOException, InterruptedException {
        List<String> command = new ArrayList<>(List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                // Not that of the tests, which are on the class path too.
                "-Dspring.config.location=classpath:/application.yml", "-cp",
                System.getProperty("java.class.path").replace(File.separator, "/"),
                "com.geosearch.GeoSearchApplication"));
        command.addAll(List.of(args));
        File out = folder.resolve("out.txt").toFile();
        File err = folder.resolve("err.txt").toFile();
        ProcessBuilder builder =
                new ProcessBuilder(command).directory(folder.toFile()).redirectOutput(out).redirectError(err);
        builder.environment().keySet().removeIf(
                name -> name.startsWith("GEOSEARCH_") || name.startsWith("VIETMAP_") || name.startsWith("SPRING_"));
        builder.environment().putAll(variables);
        int exitCode = builder.start().waitFor();
        return new Finished(exitCode, Files.readString(out.toPath(), StandardCharsets.UTF_8),
                Files.readString(err.toPath(), StandardCharsets.UTF_8));
    }
}
