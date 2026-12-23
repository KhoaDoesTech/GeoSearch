package com.geosearch.cli.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DataFilesTest {

    @TempDir
    private Path folder;

    @BeforeEach
    void writeFiles() throws IOException {
        Files.createDirectory(folder.resolve("exports"));
        for (String name : List.of("b.csv", "exports/2.csv", "exports/1.csv", "exports/3.xlsx", "Quán ăn.csv")) {
            Files.writeString(folder.resolve(name), "x");
        }
    }

    @Test
    void readsFilesOfTheFolderOfTheUser() {
        assertThat(names("b.csv", "Quán ăn.csv", folder.resolve("exports/3.xlsx").toString()))
                .containsExactly("b.csv", "Quán ăn.csv", folder.resolve("exports/3.xlsx").toString());
    }

    @Test
    void findsFilesByPatternInTheOrderOfTheirNamesAndEachOnce() {
        assertThat(names("exports/*.csv", "exports/1.csv", "?.csv"))
                .containsExactly("exports/1.csv", "exports/2.csv", "b.csv");
    }

    @Test
    void namesEveryFileThatCannotBeRead() {
        assertThatThrownBy(() -> names("b.csv", "gone.csv", "exports"))
                .isInstanceOf(CommandFailedException.class)
                .hasMessageContainingAll("gone.csv does not exist", "exports is a folder");
        for (String pattern : List.of("*.json", "gone/*.csv")) {
            assertThatThrownBy(() -> names(pattern)).hasMessage("No file matches " + pattern);
        }
    }

    private List<String> names(String... arguments) {
        return DataFiles.of(List.of(arguments), folder).stream().map(DataFiles.DataFile::name).toList();
    }
}
