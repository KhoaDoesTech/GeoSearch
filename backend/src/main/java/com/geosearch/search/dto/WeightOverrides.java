package com.geosearch.search.dto;

import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Weights to try out, only accepted by /api/v1/search. The API for applications always uses those of the server, see
 * /api/v1/search/weights for their values.
 */
public record WeightOverrides(
        @Parameter(name = "text_weight", description = "Weight of the words found, above 0",
                schema = @Schema(type = "number", exclusiveMinimumValue = 0, maximum = "1000"))
        String text,
        @Parameter(name = "phrase_weight", description = "Weight of the same word order",
                schema = @Schema(type = "number", minimum = "0", maximum = "1000"))
        String phrase,
        @Parameter(name = "distance_weight", description = "Weight of closeness to `focus`, half of it for a `partial` match",
                schema = @Schema(type = "number", minimum = "0", maximum = "1000"))
        String distance,
        @Parameter(name = "region_weight", description = "Weight of the wanted city, district or ward",
                schema = @Schema(type = "number", minimum = "0", maximum = "1000"))
        String region,
        @Parameter(name = "exact_weight", description = "Added when the query is the whole name",
                schema = @Schema(type = "number", minimum = "0", maximum = "1000"))
        String exact,
        @Parameter(name = "half_distance_km", description = "Distance at which closeness is one half, in km, above 0",
                schema = @Schema(type = "number", exclusiveMinimumValue = 0, maximum = "100000"))
        String halfDistanceKm) {
}
