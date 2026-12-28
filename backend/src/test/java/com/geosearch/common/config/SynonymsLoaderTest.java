package com.geosearch.common.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.geosearch.common.util.Synonyms;
import com.geosearch.common.util.TextNormalizer;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.logging.DeferredLogs;
import org.springframework.mock.env.MockEnvironment;

class SynonymsLoaderTest {

    @TempDir
    private Path folder;

    @AfterEach
    void builtInOnesAgain() {
        Synonyms.use(Synonyms.builtIn());
    }

    private static MockEnvironment settings(Path file) {
        return new MockEnvironment().withProperty("geosearch.synonyms-file", file.toString());
    }

    @Test
    void theServerUsesTheChosenFile() throws IOException {
        Path file = Files.writeString(folder.resolve("của tôi.txt"), "nthm => nhà thuốc hoa mai");

        new SynonymsLoader(new DeferredLogs()).postProcessEnvironment(settings(file), null);

        assertThat(TextNormalizer.searchWords("NTHM")).containsExactly("nha", "thuoc", "hoa", "mai");
        assertThat(TextNormalizer.searchWords("bv")).containsExactly("bv");
    }

    @Test
    void aWrongLineIsNamedWithItsFile() throws IOException {
        Path file = Files.writeString(folder.resolve("synonyms.txt"), "bv => bệnh viện\nnthm =>\n");

        assertThatThrownBy(() -> SynonymsLoader.read(settings(file))).isInstanceOf(InvalidSettingException.class)
                .hasMessageContaining(file.toString()).hasMessageContaining("line 2");
    }

    @Test
    void aFileThatWasChosenMustBeThere() {
        assertThatThrownBy(() -> SynonymsLoader.read(settings(folder.resolve("none.txt"))))
                .isInstanceOf(InvalidSettingException.class).hasMessageStartingWith("Cannot read");
        assertThatThrownBy(() -> SynonymsLoader.read(settings(folder))).hasMessageStartingWith("Cannot read");
    }
}
