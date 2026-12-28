package com.geosearch.common.config;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.core.env.PropertyResolver;

/**
 * The file beside the log that has the process id of a running server, so that a command can stop it. A server that was
 * started by a double click has no window for Ctrl+C.
 */
public record ServerProcess(Path file, int port) {

    private static final Pattern NAME = Pattern.compile("geosearch-(\\d{1,5})\\.pid");

    /** Empty without a log file, as in a container, which is stopped as a whole. */
    public static Optional<ServerProcess> of(PropertyResolver settings, int port) {
        return folder(settings).map(folder -> new ServerProcess(folder.resolve("geosearch-" + port + ".pid"), port));
    }

    /** All that were started with these settings and still run. The port can have been changed in the meantime. */
    public static List<ServerProcess> running(PropertyResolver settings) throws IOException {
        Path folder = folder(settings).filter(Files::isDirectory).orElse(null);
        List<ServerProcess> running = new ArrayList<>();
        if (folder == null) {
            return running;
        }
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder)) {
            for (Path file : files) {
                Matcher name = NAME.matcher(file.getFileName().toString());
                if (name.matches()) {
                    ServerProcess server = new ServerProcess(file, Integer.parseInt(name.group(1)));
                    if (server.find().isPresent()) {
                        running.add(server);
                    }
                }
            }
        }
        return running;
    }

    private static Optional<Path> folder(PropertyResolver settings) {
        String log = settings.getProperty("logging.file.name", "");
        return log.isBlank() ? Optional.empty() : Optional.of(Path.of(log).toAbsolutePath().getParent());
    }

    /** For this process, until it ends. */
    public void write() throws IOException {
        Files.writeString(file, Long.toString(ProcessHandle.current().pid()));
        file.toFile().deleteOnExit();
    }

    /** Empty when it does not run any more. */
    public Optional<ProcessHandle> find() throws IOException {
        if (!Files.isRegularFile(file)) {
            return Optional.empty();
        }
        Instant written = Files.getLastModifiedTime(file).toInstant();
        try {
            // After a crash the file stays, and another program can have got the id, which then started later.
            return ProcessHandle.of(Long.parseLong(Files.readString(file).strip()))
                    .filter(process -> process.info().startInstant().map(written::isAfter).orElse(true));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }
}
