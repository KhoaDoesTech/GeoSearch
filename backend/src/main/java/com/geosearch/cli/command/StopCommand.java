package com.geosearch.cli.command;

import com.geosearch.cli.config.Settings;
import com.geosearch.cli.support.CommandFailedException;
import com.geosearch.common.config.ServerProcess;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

@Command(name = "stop", header = "Stops the server that was started in this folder, also one without a window.",
        description = "The saved places stay. Docker and a service have commands of their own: docker compose stop, or "
                + "those of the system. The exit code is 1 when no server was stopped.")
class StopCommand implements Callable<Integer> {

    /** Longer than the server waits for running requests. */
    private static final int SECONDS = 40;

    private final Tool tool;

    @Option(names = "--port", paramLabel = "<number>", description = "Port of the server, when several run in this folder")
    private Integer port;

    StopCommand(Tool tool) {
        this.tool = tool;
    }

    @Override
    public Integer call() throws IOException, InterruptedException, ExecutionException {
        Settings settings = tool.settings().get();
        ServerProcess server = choose(settings.runningServers(), settings.port());
        Optional<ProcessHandle> process = server.find();
        if (process.isPresent()) {
            stop(process.get());
        }
        // Windows ends a program without a chance to do it itself.
        Files.deleteIfExists(server.file());
        tool.terminal().out().println("GeoSearch on port " + server.port() + " was stopped");
        return 0;
    }

    /** @param usual the port in the settings, which counts when several servers run and none was named */
    private ServerProcess choose(List<ServerProcess> running, int usual) {
        if (port == null && running.size() == 1) {
            return running.getFirst();
        }
        int wanted = port == null ? usual : port;
        return running.stream().filter(server -> server.port() == wanted).findFirst()
                .orElseThrow(() -> new CommandFailedException(running.isEmpty() || port != null
                        ? "No server that was started in " + Path.of("").toAbsolutePath() + " runs"
                                + (port == null ? "" : " on port " + port) + ". Stop it where it was started: in its "
                                + "folder, with docker compose stop, or as a service"
                        : "Several servers run. Choose one with --port: " + running.stream()
                                .map(server -> Integer.toString(server.port())).sorted()
                                .collect(Collectors.joining(", "))));
    }

    private static void stop(ProcessHandle process) throws InterruptedException, ExecutionException {
        if (!process.destroy() && process.isAlive()) {
            throw new CommandFailedException("This user may not stop the server, process " + process.pid()
                    + ". Run the command as the user who started it, or as administrator");
        }
        try {
            process.onExit().get(SECONDS, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            process.destroyForcibly();
            process.onExit().join();
        }
    }
}
