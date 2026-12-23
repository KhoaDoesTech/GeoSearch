package com.geosearch.dataset.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.geosearch.common.io.TableReader;
import com.geosearch.dataset.config.DatasetProperties;
import com.geosearch.dataset.importer.PlaceImporter;
import com.geosearch.dataset.repository.LocalPlaceStore;
import com.geosearch.search.engine.PlaceSearchEngine;
import com.geosearch.support.SampleData;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.health.contributor.Status;
import org.springframework.scheduling.TaskScheduler;

/** When the configured source is read, also while it cannot be read yet. */
class DatasetLoaderTest {

    @TempDir
    private Path folder;

    private final TaskScheduler scheduler = mock(TaskScheduler.class);

    @Test
    void triesSoonerThenLaterUntilTheSourceCanBeReadOnce() throws Exception {
        Path file = folder.resolve("places.csv");
        PlaceImporter importer = new PlaceImporter(SampleData.DIRECTORY, TableReader.Limits.NONE);
        DatasetService dataset = new DatasetService(new PlaceSearchEngine(), importer,
                new LocalPlaceStore("", importer),
                new DatasetProperties(100, 10, "", file.toString(), new DatasetProperties.Database("", "places", null)),
                new SimpleMeterRegistry());
        DatasetLoader loader = new DatasetLoader(dataset, scheduler);
        DatasetHealthIndicator health = new DatasetHealthIndicator(dataset);
        assertThat(health.health().getStatus()).isEqualTo(Status.OUT_OF_SERVICE);

        loader.start();
        // The file does not exist yet.
        for (int i = 0; i < 7; i++) {
            runNextTask();
        }
        assertThat(dataset.status().syncError()).isNotNull();
        assertThat(delaysInSeconds()).containsExactly(0L, 2L, 4L, 8L, 16L, 32L, 60L, 60L);

        Files.writeString(file, "Id,Name,Point\na,Chợ Mới,\"10,105\"\n", StandardCharsets.UTF_8);
        runNextTask();

        assertThat(dataset.status().places()).isEqualTo(1);
        assertThat(dataset.status().syncError()).isNull();
        assertThat(health.health().getStatus()).isEqualTo(Status.UP);
        assertThat(delaysInSeconds()).as("no further task").hasSize(8);
    }

    private void runNextTask() {
        ArgumentCaptor<Runnable> task = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler, atLeastOnce()).schedule(task.capture(), any(Instant.class));
        task.getValue().run();
    }

    /** How far in the future each task was planned, rounded to whole seconds. */
    private List<Long> delaysInSeconds() {
        ArgumentCaptor<Instant> times = ArgumentCaptor.forClass(Instant.class);
        verify(scheduler, atLeastOnce()).schedule(any(Runnable.class), times.capture());
        Instant now = Instant.now();
        return times.getAllValues().stream()
                .map(time -> Math.max(0, Math.round(Duration.between(now, time).toMillis() / 1000.0)))
                .toList();
    }
}
