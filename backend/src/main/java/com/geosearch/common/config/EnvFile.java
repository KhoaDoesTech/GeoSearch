package com.geosearch.common.config;

import com.geosearch.common.util.Encodings;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/** The file {@code .env} of the folder in which GeoSearch was started, and where else it was put by mistake. */
public record EnvFile(Path folder) {

    /** Variables that the scripts of the command line set themselves. */
    public static final String OF_THE_SCRIPTS = "GEOSEARCH_CLI_";
    private static final String NAME = ".env";
    /**
     * With the extension that Windows adds and hides, and for the source code in the folder of the server or in the main
     * folder, when GeoSearch was started in the other one.
     */
    private static final List<String> MISTAKES = List.of(".env.txt", "env.txt", "env", "backend/.env", "../.env");
    /** Not the settings of another program. */
    private static final Pattern OF_GEOSEARCH = Pattern.compile("(?m)^\\uFEFF?\\s*(?:GEOSEARCH|VIETMAP)_\\w+\\s*=");

    /** A file that is not read, and what to do about it. */
    public record Mistake(Path file, String advice) {
    }

    /** The one that is read. */
    public static EnvFile ofThisProgram() {
        return new EnvFile(Path.of("").toAbsolutePath());
    }

    public Path path() {
        return folder.resolve(NAME);
    }

    public boolean exists() {
        return Files.isRegularFile(path());
    }

    /** Where the settings come from. Docker Compose reads its .env itself and passes it on as variables. */
    public String describe() {
        return describe(System.getenv());
    }

    String describe(Map<String, String> environment) {
        if (exists()) {
            return path().toString();
        }
        long variables = environment.entrySet().stream()
                .filter(variable -> OF_GEOSEARCH.matcher(variable.getKey() + "=").matches())
                .filter(variable -> !variable.getKey().startsWith(OF_THE_SCRIPTS) && !variable.getValue().isBlank())
                .count();
        return (variables == 0 ? "the defaults"
                : variables + (variables == 1 ? " variable" : " variables") + " of Docker or the system")
                + ", there is no " + path();
    }

    /** A file with settings of GeoSearch that is not read. Only looked for when there is no .env. */
    public Optional<Mistake> mistake() {
        return exists() ? Optional.empty() : MISTAKES.stream()
                .map(mistake -> folder.resolve(mistake).normalize())
                .filter(EnvFile::hasSettings)
                .findFirst()
                .map(file -> new Mistake(file, file.endsWith(NAME) && file.startsWith(folder)
                        ? "Start GeoSearch in the folder " + file.getParent()
                        : "Move it to " + path()));
    }

    private static boolean hasSettings(Path file) {
        try {
            if (!Files.isRegularFile(file)) {
                return false;
            }
            byte[] content = Files.readAllBytes(file);
            return OF_GEOSEARCH.matcher(new String(content, Encodings.of(content))).find();
        } catch (IOException e) {
            return false;
        }
    }
}
