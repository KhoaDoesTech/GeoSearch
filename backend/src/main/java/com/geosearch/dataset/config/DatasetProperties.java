package com.geosearch.dataset.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Where the places of the dataset are. Changes through the API go to the database, or without one to a file in
 * {@code storageDir}. The files of the import path are read in addition and never written.
 *
 * @param maxRows of one file, request or database
 * @param maxColumns of one row
 * @param storageDir where the places of the API are saved without a database, empty to keep them in memory only
 * @param importPath a folder whose .xlsx, .csv and .json files are read, or one such file, empty for none
 * @param database the database of the places, without a URL none
 */
@Validated
@ConfigurationProperties("geosearch.dataset")
public record DatasetProperties(
        @Min(1) int maxRows, @Min(1) int maxColumns, @DefaultValue("") String storageDir,
        @DefaultValue("") String importPath, @DefaultValue @Valid Database database) {

    /**
     * @param url postgresql://user:password@host:5432/database, or a JDBC URL. A driver other than PostgreSQL has to
     *         be added, see the installation guide. Empty for no database
     * @param table the table of the places, with the schema if needed
     * @param timeout of one statement
     */
    public record Database(
            @DefaultValue("") String url, @DefaultValue("places") String table,
            @DefaultValue("1m")
            @DurationMin(seconds = 1, message = "must be at least 1s, written with its unit as in 60s")
            Duration timeout) {

        /** The URL holds the password, so it is never shown. */
        @Override
        public String toString() {
            return "Database[table=" + table + ", timeout=" + timeout + "]";
        }
    }
}
