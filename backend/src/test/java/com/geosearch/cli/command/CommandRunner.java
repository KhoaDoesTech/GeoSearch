package com.geosearch.cli.command;

import com.geosearch.cli.config.TestSettings;
import com.geosearch.cli.support.Terminal;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Path;
import java.util.Map;

/** Runs commands as a user does, and keeps what they print. */
public final class CommandRunner {

    private final Map<String, String> variables;
    private final Path folder;

    public record Output(int exitCode, String out, String err) {

        String all() {
            return out + err;
        }
    }

    public CommandRunner(Path folder, Map<String, String> variables) {
        this.folder = folder;
        this.variables = variables;
    }

    public Output run(String... args) {
        StringWriter out = new StringWriter();
        StringWriter err = new StringWriter();
        Terminal terminal = new Terminal(new PrintWriter(out, true), new PrintWriter(err, true), false);
        int exitCode = GeoSearchCommand
                .commandLine(new Tool(terminal, () -> TestSettings.of(variables), folder))
                .execute(args);
        return new Output(exitCode, out.toString().replace("\r", ""), err.toString().replace("\r", ""));
    }
}
