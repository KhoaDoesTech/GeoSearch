package com.geosearch.cli.check;

import com.geosearch.cli.config.Settings;
import com.geosearch.common.config.EnvFile;
import com.geosearch.common.config.SynonymsLoader;
import com.geosearch.common.util.Encodings;
import java.io.IOException;
import java.nio.file.Files;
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
        EnvFile env = EnvFile.ofThisProgram();
        Set<String> names = settings.namesInEnvFile();
        report.ok(TOPIC, names.isEmpty() ? env.describe() : names.size() + (names.size() == 1 ? " setting in " : " settings in ") + env.path());
        env.mistake().ifPresent(mistake ->
                report.warning(TOPIC, mistake.file() + " is not read", mistake.advice()));
        if (env.exists()) {
            // Not readAllLines, which fails when a comment is not in UTF-8. The server reads such a file.
            byte[] content = Files.readAllBytes(env.path());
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
        List<Settings.Problem> problems = settings.problems();
        for (Settings.Problem problem : problems) {
            report.problem(TOPIC, problem.variables() + ": " + problem.reason(), "The server does not start with it");
        }
        if (problems.stream().noneMatch(problem -> problem.variables().contains(SynonymsLoader.VARIABLE))) {
            report.ok("Synonyms", settings.synonyms());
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
