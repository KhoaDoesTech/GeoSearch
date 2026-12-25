package com.geosearch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assumptions.assumeThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** .env.example lists every setting of the server and of Docker Compose, with its real default. */
class SettingsTest {

    /** The folder backend. Maven runs the tests in another one and names it. */
    private static final Path BACKEND = Path.of(System.getProperty("basedir", "")).toAbsolutePath();
    private static final Path ROOT = BACKEND.getParent();
    private static final Path RESOURCES = BACKEND.resolve("src/main/resources");
    private static final Pattern DOCUMENTED = Pattern.compile("(?m)^([A-Z][A-Z0-9_]*)=(.*)$");
    /** ${NAME:default} */
    private static final Pattern OF_SPRING = Pattern.compile("\\$\\{([A-Z][A-Z0-9_]*):([^}]*)}");
    /** ${NAME:-default} and ${NAME:+used when set} */
    private static final Pattern OF_COMPOSE = Pattern.compile("\\$\\{([A-Z][A-Z0-9_]*)(?::-([^}]*))?");

    private final Map<String, String> documented = variables(DOCUMENTED, BACKEND.resolve(".env.example"));

    @Test
    void everySettingOfTheServerIsDocumentedWithItsDefault() {
        Map<String, String> used = variables(
                OF_SPRING, RESOURCES.resolve("application.yml"), RESOURCES.resolve("application-prod.yml"));

        assertThat(used).isNotEmpty();
        assertThat(documented).containsAllEntriesOf(used);
    }

    @Test
    void everySettingOfDockerComposeIsDocumentedWithItsDefault() {
        assumeWholeProject();
        for (String file : List.of("docker-compose.yml", "docker-compose.dev.yml", "packaging/docker-compose.yml")) {
            assertThat(documented).as(file).containsAllEntriesOf(variables(OF_COMPOSE, ROOT.resolve(file)));
        }
    }

    @Test
    void noSettingIsDocumentedThatNothingReads() {
        assumeWholeProject();
        Map<String, String> used = variables(OF_SPRING, RESOURCES.resolve("application.yml"));
        used.putAll(variables(OF_COMPOSE, ROOT.resolve("packaging/docker-compose.yml")));

        assertThat(documented.keySet().stream().filter(name -> name.startsWith("GEOSEARCH_")))
                .isSubsetOf(used.keySet());
    }

    /** The folder backend can also be used on its own. */
    private static void assumeWholeProject() {
        assumeThat(ROOT.resolve("packaging/docker-compose.yml")).exists();
    }

    /** By name. Fails when a file gives the same variable different defaults. */
    private static Map<String, String> variables(Pattern pattern, Path... files) {
        return List.of(files).stream()
                .flatMap(file -> pattern.matcher(read(file)).results().toList().stream())
                .collect(Collectors.toMap(match -> match.group(1), SettingsTest::defaultValue,
                        (first, second) -> {
                            assertThat(second).isEqualTo(first);
                            return first;
                        }, TreeMap::new));
    }

    private static String defaultValue(MatchResult match) {
        return match.group(2) == null ? "" : match.group(2).strip();
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new AssertionError("Cannot read " + file.toAbsolutePath().normalize(), e);
        }
    }
}
