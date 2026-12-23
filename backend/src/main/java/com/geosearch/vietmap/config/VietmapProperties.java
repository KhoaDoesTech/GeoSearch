package com.geosearch.vietmap.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * The connection to VietMap.
 *
 * @param cacheTime how long a result is reused before VietMap is asked again
 * @param pauseAfterError how long VietMap is left alone after it failed
 */
@Validated
@ConfigurationProperties("geosearch.vietmap")
public record VietmapProperties(
        @DefaultValue("") String apiKey, @NotBlank String baseUrl, @NotNull Duration timeout,
        @NotNull Duration cacheTime, @NotNull Duration pauseAfterError) {

    /** Without a key VietMap is never asked. */
    public boolean enabled() {
        return !apiKey.isBlank();
    }

    /** Never shows the key, in logs or errors. */
    @Override
    public String toString() {
        return "VietmapProperties[baseUrl=" + baseUrl + ", timeout=" + timeout + "]";
    }
}
