package com.geosearch.dataset.service;

import com.geosearch.common.exception.ApiException;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Component;

/**
 * Reads the import files and database after the start, and again with growing pauses until that worked once, such as
 * while the database starts. After that they are read on request, see {@code POST /api/v1/dataset/sync}.
 */
@Component
class DatasetLoader {

    private static final Logger log = LoggerFactory.getLogger(DatasetLoader.class);
    private static final Duration FIRST_RETRY = Duration.ofSeconds(2);
    private static final Duration LONGEST_RETRY = Duration.ofMinutes(1);

    private final DatasetService dataset;
    private final TaskScheduler scheduler;

    DatasetLoader(DatasetService dataset, TaskScheduler scheduler) {
        this.dataset = dataset;
        this.scheduler = scheduler;
    }

    /** After the start, so that the server answers at once, also while a large source loads. */
    @EventListener(ApplicationReadyEvent.class)
    void start() {
        if (dataset.needsLoading()) {
            scheduler.schedule(() -> load(FIRST_RETRY), Instant.now());
        }
    }

    private void load(Duration retry) {
        // A sync of an operator may have worked in the meantime.
        if (dataset.status().syncedAt() != null) {
            return;
        }
        try {
            dataset.sync();
        } catch (ApiException e) {
            log.info("Trying again in {} s", retry.toSeconds());
            Duration longer = retry.multipliedBy(2);
            Duration next = longer.compareTo(LONGEST_RETRY) < 0 ? longer : LONGEST_RETRY;
            scheduler.schedule(() -> load(next), Instant.now().plus(retry));
        }
    }
}
