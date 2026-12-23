package com.geosearch.dataset.service;

import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.stereotype.Component;

/**
 * Not ready until the import files or database have been read once, so that no traffic reaches an empty server. A
 * database that fails later does not make it unready: the places in memory are searched as before.
 */
@Component
class DatasetHealthIndicator implements HealthIndicator {

    private final DatasetService dataset;

    DatasetHealthIndicator(DatasetService dataset) {
        this.dataset = dataset;
    }

    @Override
    public Health health() {
        DatasetService.Status status = dataset.status();
        boolean loaded = !dataset.hasSources() || status.syncedAt() != null;
        Health.Builder health = loaded ? Health.up() : Health.outOfService();
        health.withDetail("places", status.places());
        if (status.syncError() != null) {
            health.withDetail("sync_error", status.syncError());
        }
        return health.build();
    }
}
