package com.geosearch.dataset.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DatasetConfigTest {

    @TempDir
    private Path data;

    @Test
    void letsFilesWaitInTheDataFolderWithOnePlaceForEachPort() throws IOException {
        assertThat(DatasetConfig.uploadFolder(data.toString(), 8080)).isDirectory().isEqualTo(data.resolve("uploads-8080"));
        assertThat(DatasetConfig.uploadFolder(data.toString(), 8081)).isEqualTo(data.resolve("uploads-8081"));
    }

    @Test
    void usesTheTemporaryFolderWithoutAUsableDataFolder() throws IOException {
        Path file = Files.createFile(data.resolve("file"));
        for (String unusable : new String[] {"", file.toString()}) {
            Path folder = DatasetConfig.uploadFolder(unusable, 8080);
            assertThat(folder).isDirectory().hasParent(Path.of(System.getProperty("java.io.tmpdir")));
            Files.delete(folder);
        }
    }

    @Test
    void deletesOnlyWhatAnEarlierServerLeft() throws IOException {
        Path left = Files.createFile(data.resolve("left.tmp"));
        Path arriving = Files.createFile(data.resolve("arriving.tmp"));
        Files.setLastModifiedTime(left, FileTime.fromMillis(1_000));
        DatasetConfig.deleteOlder(data, FileTime.fromMillis(2_000));
        assertThat(left).doesNotExist();
        assertThat(arriving).exists();
    }
}
