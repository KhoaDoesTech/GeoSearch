package com.geosearch.cli.command;

import static org.assertj.core.api.Assertions.assertThat;

import com.geosearch.cli.command.CommandRunner.Output;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class StopCommandTest {

    @TempDir
    private Path folder;
    private Process server;

    /** Any program that waits for input. */
    @BeforeEach
    void start() throws IOException {
        server = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "jshell").toString()).start();
    }

    @AfterEach
    void end() {
        server.descendants().forEach(ProcessHandle::destroyForcibly);
        server.destroyForcibly();
    }

    @Test
    void stopsTheServerOfThePortInTheSettings() throws Exception {
        write(8123, Long.toString(server.pid()));

        Output result = stop();

        assertThat(result.out()).isEqualTo("GeoSearch on port 8123 was stopped\n");
        assertThat(result.exitCode()).isZero();
        assertThat(server.waitFor(5, TimeUnit.SECONDS)).isTrue();
        assertThat(folder).isEmptyDirectory();
    }

    /** As when the port in .env was changed while the server ran. */
    @Test
    void stopsTheOnlyServerOnWhateverPortItRuns() throws Exception {
        write(9000, Long.toString(server.pid()));

        assertThat(stop("--port", "8123").exitCode()).isEqualTo(1);
        assertThat(server.isAlive()).isTrue();
        assertThat(stop().out()).isEqualTo("GeoSearch on port 9000 was stopped\n");
        assertThat(server.waitFor(5, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void asksForThePortWhenSeveralRun() throws Exception {
        write(9000, Long.toString(server.pid()));
        write(9001, Long.toString(server.pid()));

        Output result = stop();

        assertThat(result.err()).contains("--port: 9000, 9001");
        assertThat(result.exitCode()).isEqualTo(1);
        assertThat(server.isAlive()).isTrue();
        assertThat(stop("--port", "9001").exitCode()).isZero();
        assertThat(server.waitFor(5, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void prefersThePortInTheSettings() throws IOException {
        write(9000, Long.toString(server.pid()));
        write(8123, Long.toString(server.pid()));

        assertThat(stop().out()).contains("port 8123");
    }

    @Test
    void neverStopsAProgramThatGotTheIdOfAServerThatCrashed() throws IOException {
        Path file = write(8123, Long.toString(server.pid()));
        Files.setLastModifiedTime(file, FileTime.from(Instant.now().minusSeconds(3600)));

        assertThat(stop().exitCode()).isEqualTo(1);
        assertThat(server.isAlive()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "not a number", "999999999"})
    void saysWhereElseToStopIt(String content) throws IOException {
        write(8123, content);

        Output result = stop();

        assertThat(result.err()).contains("No server that was started in", "docker compose stop");
        assertThat(result.exitCode()).isEqualTo(1);
    }

    private Output stop(String... options) {
        String[] arguments = new String[options.length + 1];
        arguments[0] = "stop";
        System.arraycopy(options, 0, arguments, 1, options.length);
        return new CommandRunner(folder, Map.of("GEOSEARCH_PORT", "8123", "LOGGING_FILE_NAME",
                folder.resolve("geosearch.log").toString())).run(arguments);
    }

    private Path write(int port, String content) throws IOException {
        return Files.writeString(folder.resolve("geosearch-" + port + ".pid"), content);
    }
}
