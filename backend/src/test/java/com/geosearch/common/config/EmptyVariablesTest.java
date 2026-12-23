package com.geosearch.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;

/** Which source of a setting counts: the environment, then a Docker secret, then .env, and never an empty one. */
class EmptyVariablesTest {

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {
            // Environment, secret, .env, what counts
            "-,    secret, -,    secret",
            "'',   secret, -,    secret",
            "' ',  secret, -,    secret",
            "'',   secret, '',   secret",
            "-,    secret, '',   secret",
            "'',   -,      file, file",
            "real, secret, file, real",
            "'',   -,      '',   ''",
    })
    void anEmptyAdminKeyNeverHidesARealOne(String variable, String secret, String line, String key,
            @TempDir Path folder) throws IOException {
        assertThat(property("geosearch.api.admin-key", "GEOSEARCH_ADMIN_KEY", variable, secret, line, folder))
                .isEqualTo(key);
    }

    @ParameterizedTest
    @CsvSource({
            "GEOSEARCH_IMPORT_PATH, geosearch.dataset.import-path, import",
            "GEOSEARCH_DATA_DIR,    geosearch.data-dir,            data",
            "LOGGING_FILE_NAME,     logging.file.name,             logs/geosearch.log",
    })
    void emptyTurnsAFolderOrFileOff(String name, String property, String byDefault, @TempDir Path folder)
            throws IOException {
        assertThat(property(property, name, null, null, null, folder)).isEqualTo(byDefault);
        assertThat(property(property, name, "", null, null, folder)).isEmpty();
        assertThat(property(property, name, null, null, "", folder)).isEmpty();
    }

    @Test
    void otherVariablesHaveTheirDefaultWhenEmpty(@TempDir Path folder) throws IOException {
        assertThat(property("server.port", "GEOSEARCH_PORT", "", null, null, folder)).isEqualTo("8080");
        assertThat(property("spring.web.resources.add-mappings", "GEOSEARCH_WEB_ENABLED", null, null, "", folder))
                .isEqualTo("true");
    }

    /** What the server reads for a property. Null for a source that does not have the variable. */
    private static String property(String property, String name, String variable, String secret, String line,
            Path folder) throws IOException {
        Path file = folder.resolve(".env");
        Path secrets = Files.createDirectories(folder.resolve("secrets"));
        Files.deleteIfExists(file);
        if (line != null) {
            Files.writeString(file, name + "=" + line);
        }
        if (secret != null) {
            Files.writeString(secrets.resolve(name), secret);
        }
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().replace(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
                new SystemEnvironmentPropertySource(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
                        variable == null ? Map.of() : Map.of(name, variable)));
        environment.getPropertySources().addFirst(new MapPropertySource("test", Map.of(
                "spring.config.location", "classpath:/application.yml",
                "spring.config.import", "optional:file:" + slashes(file) + "[.env],optional:configtree:"
                        + slashes(secrets) + "/")));

        new EmptyVariables().postProcessEnvironment(environment, null);
        ConfigDataEnvironmentPostProcessor.applyTo(environment);

        return environment.getProperty(property);
    }

    private static String slashes(Path path) {
        return path.toString().replace('\\', '/');
    }
}
