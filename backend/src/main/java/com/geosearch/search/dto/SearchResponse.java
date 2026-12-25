package com.geosearch.search.dto;

import com.geosearch.search.model.ScoringWeights;
import com.geosearch.search.model.SearchOutcome;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** The places of {@link AutocompleteResponse} with their score, signals and the weights that were used. */
@Schema(description = "The same ranked list with scores, to tune the ranking")
public record SearchResponse(
        @Schema(description = "The text that was searched", example = "tran phu")
        String query,
        @Schema(description = "In the order to show")
        List<ScoredPlace> results,
        @Schema(description = "How many results each source had before the list was cut to `limit`")
        SearchOutcome.Total total,
        @Schema(nullable = true, description = "Why your places are missing. Null when the search worked")
        String datasetError,
        @Schema(nullable = true, description = "Why VietMap results are missing. Null when it worked or VietMap "
                + "was not asked")
        String vietmapError,
        @Schema(description = "The weights that ranked these results")
        ScoringWeights weights) {

    public static SearchResponse of(String query, SearchOutcome outcome, ScoringWeights weights) {
        return new SearchResponse(query, outcome.results().stream().map(ScoredPlace::of).toList(), outcome.total(),
                outcome.datasetError(), outcome.vietmapError(), weights);
    }
}
