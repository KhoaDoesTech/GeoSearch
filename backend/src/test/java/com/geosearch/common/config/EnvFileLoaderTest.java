package com.geosearch.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ByteArrayResource;

class EnvFileLoaderTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', nullValues = "-", value = {
            "KEY=value              | value",
            "  KEY = value          | value",
            // Empty is not set, so that a Docker secret of the same name counts.
            "KEY=                   | -",
            "KEY=''                 | -",
            "#KEY=value             | -",
            "KEY=a=b                | a=b",
            // Quotes are not part of the value, and keep # and $.
            "KEY='p#1 $x'           | p#1 $x",
            "KEY=\"two words\"      | two words",
            "KEY='value' # why      | value",
            "KEY=value # why        | value",
            "KEY= # why             | -",
            "KEY=a#b                | a#b",
            "KEY=it's               | it's",
            "KEY=C:\\data\\new      | C:\\data\\new",
            "KEY=Dữ liệu            | Dữ liệu",
            "not a setting          | -",
    })
    void readsValuesAsDockerComposeDoes(String line, String value) throws IOException {
        assertThat(load(line).getProperty("KEY")).isEqualTo(value);
        assertThat(load("# first\r\n" + line + "\r\nOTHER=x\r\n").getProperty("KEY")).isEqualTo(value);
        assertThat(load("\uFEFF" + line).getProperty("KEY")).isEqualTo(value);
    }

    /** As Notepad and older versions of PowerShell save it. */
    @Test
    void readsAFileInUtf16() throws IOException {
        for (Charset charset : List.of(StandardCharsets.UTF_16LE, StandardCharsets.UTF_16BE)) {
            byte[] content = "\uFEFFKEY=Dữ liệu\r\n".getBytes(charset);

            assertThat(new EnvFileLoader().load("test", new ByteArrayResource(content)).getFirst().getProperty("KEY"))
                    .isEqualTo("Dữ liệu");
        }
    }

    /** For the placeholders of application.yml, and for the names that Spring itself knows. */
    @Test
    void aVariableOfTheFileWorksLikeOneOfTheEnvironment(@TempDir Path folder) throws IOException {
        Path file = Files.writeString(folder.resolve(".env"),
                "SPRING_PROFILES_ACTIVE=prod\nGEOSEARCH_PORT=9090\nSERVER_ADDRESS=127.0.0.1\n");
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        environment.getPropertySources().addFirst(new MapPropertySource("test", Map.of(
                "spring.config.location", "classpath:/application.yml",
                "spring.config.import", "file:" + file.toString().replace('\\', '/') + "[.env]")));

        ConfigDataEnvironmentPostProcessor.applyTo(environment);

        assertThat(environment.getActiveProfiles()).containsExactly("prod");
        assertThat(environment.getProperty("server.port")).isEqualTo("9090");
        assertThat(Binder.get(environment).bind("server.address", String.class).get()).isEqualTo("127.0.0.1");
    }

    private static PropertySource<?> load(String content) throws IOException {
        return new EnvFileLoader().load("test", new ByteArrayResource(content.getBytes(StandardCharsets.UTF_8)))
                .getFirst();
    }
}
