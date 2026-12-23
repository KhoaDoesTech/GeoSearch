package com.geosearch.cli.check;

import com.geosearch.cli.config.Settings;
import com.geosearch.common.util.Encodings;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import org.apache.lucene.search.spell.LevenshteinDistance;

/** Values the server cannot use, and names in .env that it does not know. */
public final class SettingsCheck {

    private static final String TOPIC = "Settings";
    private static final Path ENV_FILE = Path.of(".env");
    /** What EnvFileLoader reads as a setting. It may be empty, which counts as not set. */
    private static final Pattern SETTING = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*\\s*=.*");
    /** From 0, nothing in common, to 1. Lower ones would be guesses. */
    private static final float SIMILAR = 0.6f;

    private final Settings settings;
    private final Report report;

    public SettingsCheck(Settings settings, Report report) {
        this.settings = settings;
        this.report = report;
    }

    public void run() throws IOException {
        Set<String> names = settings.namesInEnvFile();
        if (names.isEmpty()) {
            report.ok(TOPIC, "No settings in " + ENV_FILE.toAbsolutePath() + ", the defaults and the variables of the "
                    + "system count");
        } else {
            report.ok(TOPIC, names.size() + " settings in .env");
        }
        if (Files.isRegularFile(ENV_FILE)) {
            // Not readAllLines, which fails when a comment is not in UTF-8. The server reads such a file.
            byte[] content = Files.readAllBytes(ENV_FILE);
            checkLines(new String(content, Encodings.of(content)).lines().toList());
        }
        for (String name : settings.unknownNames()) {
            report.warning(TOPIC, name + " is no setting of GeoSearch and has no effect", similar(name)
                    .map(known -> "Did you mean " + known + "?")
                    .orElse("All settings are in .env.example"));
        }
        for (String name : settings.overridden()) {
            report.warning(TOPIC, name + " in .env has no effect: the system has a variable with this name",
                    "Remove one of them");
        }
        for (Settings.Problem problem : settings.problems()) {
            report.problem(TOPIC, problem.variables() + ": " + problem.reason(), "The server does not start with it");
        }
    }

    /** Lines that the server passes over. They are not shown, because they can hold a key. */
    private void checkLines(List<String> lines) {
        List<String> ignored = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i).replace("\uFEFF", "").strip();
            if (!line.isEmpty() && !line.startsWith("#") && !SETTING.matcher(line).matches()) {
                ignored.add(Integer.toString(i + 1));
            }
        }
        if (!ignored.isEmpty()) {
            report.warning(TOPIC, "Not read in .env: line " + String.join(", ", ignored),
                    "Write one NAME=value per line, and # in front of a comment");
        }
    }

    private Optional<String> similar(String name) {
        LevenshteinDistance distance = new LevenshteinDistance();
        return settings.knownNames().stream()
                .max(Comparator.comparing(known -> distance.getDistance(name, known)))
                .filter(known -> distance.getDistance(name, known) >= SIMILAR);
    }
}
