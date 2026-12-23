package com.geosearch.dataset.config;

import com.geosearch.common.io.TableReader;
import com.geosearch.dataset.importer.PlaceImporter;
import com.geosearch.dataset.repository.DatabasePlaceStore;
import com.geosearch.dataset.repository.LocalPlaceStore;
import com.geosearch.dataset.repository.PlaceStore;
import com.geosearch.geography.service.AdminDirectory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** The importer with the limits of the configuration, the store of the places, and the scheduler of the first load. */
@Configuration
@EnableScheduling
public class DatasetConfig {

    @Bean
    PlaceImporter placeImporter(AdminDirectory directory, DatasetProperties properties) {
        return new PlaceImporter(directory, new TableReader.Limits(properties.maxRows(), properties.maxColumns()));
    }

    @Bean
    PlaceStore placeStore(DatasetProperties properties, PlaceImporter importer) {
        return properties.database().url().isBlank()
                ? new LocalPlaceStore(properties.storageDir(), importer)
                : new DatabasePlaceStore(properties.database(), properties.maxRows(), importer);
    }
}
