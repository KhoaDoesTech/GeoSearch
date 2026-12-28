package com.geosearch.search.model;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * What a search found.
 *
 * @param datasetError why there are no places of the dataset, null when that search worked
 * @param vietmapError the same for VietMap
 */
public record SearchOutcome(
        List<SearchResult.Ranked> results, Total total, String datasetError, String vietmapError) {

    /** How many results each source had before the list was cut, so that a client knows whether there are more. */
    @Schema(description = "How many results each source had")
    public record Total(
            @Schema(description = "Matches in your data", example = "3") long dataset,
            @Schema(description = "Results from VietMap", example = "5") long vietmap) {
    }
}
