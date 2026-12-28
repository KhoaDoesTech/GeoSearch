package com.geosearch.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.geosearch.common.config.EnvFile.Mistake;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class EnvFileTest {

    @TempDir
    private Path parent;
    private Path folder;

    @BeforeEach
    void createFolder() throws IOException {
        folder = Files.createDirectories(parent.resolve("geosearch"));
    }

    @ParameterizedTest
    @ValueSource(strings = {".env.txt", "env", "../.env"})
    void findsAFileThatIsNotRead(String name) throws IOException {
        Path file = write(name, "# settings\nVIETMAP_API_KEY=test\n");

        assertThat(new EnvFile(folder).mistake())
                .contains(new Mistake(file, "Move it to " + folder.resolve(".env")));
    }

    @Test
    void saysInWhichFolderTheSourceCodeIsStarted() throws IOException {
        Path file = write("backend/.env", "VIETMAP_API_KEY=test");

        assertThat(new EnvFile(folder).mistake())
                .contains(new Mistake(file, "Start GeoSearch in the folder " + folder.resolve("backend")));
    }

    @Test
    void doesNotLookFurtherWhenThereIsOne() throws IOException {
        write(".env", "");
        write(".env.txt", "VIETMAP_API_KEY=test");

        assertThat(new EnvFile(folder).exists()).isTrue();
        assertThat(new EnvFile(folder).mistake()).isEmpty();
    }

    @Test
    void aFileOfWindowsCanStartWithAByteOrderMark() throws IOException {
        write(".env.txt", "\uFEFFVIETMAP_API_KEY=test");

        assertThat(new EnvFile(folder).mistake()).isPresent();
    }

    @Test
    void saysWhereTheSettingsComeFrom() throws IOException {
        EnvFile env = new EnvFile(folder);

        assertThat(env.describe(Map.of("GEOSEARCH_CLI_DIR", "/", "PATH", "/bin"))).startsWith("the defaults");
        assertThat(env.describe(Map.of("VIETMAP_API_KEY", "test"))).startsWith("1 variable of Docker");
        write(".env", "");
        assertThat(env.describe(Map.of())).isEqualTo(env.path().toString());
    }

    @Test
    void ignoresTheSettingsOfOtherPrograms() throws IOException {
        write("../.env", "DATABASE_URL=postgresql://localhost/shop");

        assertThat(new EnvFile(folder).mistake()).isEmpty();
    }

    private Path write(String name, String content) throws IOException {
        Path file = folder.resolve(name).normalize();
        Files.createDirectories(file.getParent());
        return Files.writeString(file, content);
    }
}
