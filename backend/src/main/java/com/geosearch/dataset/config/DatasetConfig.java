package com.geosearch.dataset.config;

import com.geosearch.common.config.InvalidSettingException;
import com.geosearch.dataset.importer.PlaceImporter;
import com.geosearch.dataset.repository.DatabasePlaceStore;
import com.geosearch.dataset.repository.LocalPlaceStore;
import com.geosearch.dataset.repository.PlaceStore;
import com.geosearch.geography.service.AdminDirectory;
import jakarta.servlet.MultipartConfigElement;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.servlet.autoconfigure.MultipartProperties;
import org.springframework.context.ApplicationListener;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
public class DatasetConfig {

    private static final Logger log = LoggerFactory.getLogger(DatasetConfig.class);

    /**
     * There is no fixed limit for a file. What is larger than the whole memory of the server cannot become places in it,
     * so that is refused before it fills the disk.
     */
    @Bean
    MultipartConfigElement uploads(MultipartProperties multipart, DatasetProperties dataset,
            @Value("${server.port}") int port) throws IOException {
        long memory = Runtime.getRuntime().maxMemory();
        return new MultipartConfigElement(uploadFolder(dataset.storageDir(), port).toString(), memory, memory,
                (int) multipart.getFileSizeThreshold().toBytes());
    }

    /**
     * Where files wait for their turn. In the data folder, because the temporary folder of a container is its memory.
     * Each port has its own, so that two servers do not share one.
     */
    static Path uploadFolder(String dataFolder, int port) throws IOException {
        if (!dataFolder.isBlank()) {
            Path folder = InvalidSettingException.path("GEOSEARCH_DATA_DIR", dataFolder).resolve("uploads-" + port);
            try {
                return Files.createDirectories(folder.toAbsolutePath());
            } catch (IOException e) {
                log.warn("The server cannot write to {}, so places can only be saved in a database", dataFolder, e);
            }
        }
        return Files.createTempDirectory("geosearch-uploads-");
    }

    /** Not before the server has its port: until then the folder can belong to another one that still runs. */
    @Bean
    ApplicationListener<ApplicationReadyEvent> uploadCleaner(MultipartConfigElement uploads) {
        FileTime start = FileTime.fromMillis(ManagementFactory.getRuntimeMXBean().getStartTime());
        return ready -> deleteOlder(Path.of(uploads.getLocation()), start);
    }

    /** What a server left that was killed while it received a file. */
    static void deleteOlder(Path folder, FileTime start) {
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder)) {
            for (Path file : files) {
                if (Files.getLastModifiedTime(file).compareTo(start) < 0) {
                    Files.delete(file);
                }
            }
        } catch (IOException | DirectoryIteratorException e) {
            log.warn("Old files in {} could not be deleted", folder, e);
        }
    }

    @Bean
    PlaceImporter placeImporter(AdminDirectory directory) {
        return new PlaceImporter(directory);
    }

    @Bean
    PlaceStore placeStore(DatasetProperties properties, PlaceImporter importer) {
        if (properties.database().url().isBlank()) {
            return new LocalPlaceStore(properties.storageDir(), importer);
        }
        LocalPlaceStore.savedIn(properties.storageDir()).ifPresent(file -> log.warn(
                "The places are in the database now. {} is no longer read: import it once to keep its places, then "
                        + "delete it", file));
        return new DatabasePlaceStore(properties.database(), importer);
    }
}
