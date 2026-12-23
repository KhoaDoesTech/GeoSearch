package com.geosearch.common.config;

import jakarta.validation.constraints.Min;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Who may call the API, and how often.
 *
 * @param requestsPerMinute per client address, 0 for no limit
 * @param changesPerMinute the same for changing data
 * @param adminKey needed to change data when set, empty to need none
 * @param allowedOrigins web pages of other origins that may call the API
 */
@Validated
@ConfigurationProperties("geosearch.api")
public record ApiProperties(
        @Min(0) int requestsPerMinute, @Min(0) int changesPerMinute, @DefaultValue("") String adminKey,
        @DefaultValue List<String> allowedOrigins) {

    public boolean adminKeyRequired() {
        return !adminKey.isBlank();
    }

    /** Never shows the key, in logs or errors. */
    @Override
    public String toString() {
        return "ApiProperties[requestsPerMinute=" + requestsPerMinute + ", changesPerMinute=" + changesPerMinute
                + ", allowedOrigins=" + allowedOrigins + "]";
    }
}
