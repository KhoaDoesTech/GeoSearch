package com.geosearch.search.config;

import com.geosearch.search.model.ScoringWeights;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** How places are ranked and how many are returned. */
@Validated
@ConfigurationProperties("geosearch")
public record SearchProperties(@NotNull ScoringWeights weights, @NotNull @Valid Results results) {

    /**
     * @param defaultLimit how many results a request without a limit gets
     * @param maxLimit the highest limit a request can ask for
     * @param minSourceShare part of the list that is kept for each source, at most one half
     */
    public record Results(
            @Min(1) int defaultLimit, int maxLimit, @DecimalMin("0") @DecimalMax("0.5") double minSourceShare) {

        public Results {
            if (maxLimit < defaultLimit) {
                throw new IllegalArgumentException("geosearch.results.max-limit must be at least the default-limit");
            }
        }
    }
}
