package com.geosearch.search.dto;

import com.geosearch.search.model.SearchOutcome;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(description = "The ranked list for applications")
public record AutocompleteResponse(
        @Schema(description = "The text that was searched", example = "tran phu")
        String query,
        @Schema(description = "In the order to show")
        List<PlaceResult> results,
        @Schema(description = "How many results each source had before the list was cut to `limit`")
        SearchOutcome.Total total,
        @Schema(nullable = true, description = "Why your places are missing. Null when the search worked")
        String datasetError,
        @Schema(nullable = true, description = "Why VietMap results are missing, for example `Cannot reach "
                + "VietMap.`. Null when it worked or VietMap was not asked")
        String vietmapError) {

    public static AutocompleteResponse of(String query, SearchOutcome outcome) {
        List<PlaceResult> places = outcome.results().stream().map(ranked -> PlaceResult.of(ranked.result())).toList();
        return new AutocompleteResponse(
                query, places, outcome.total(), outcome.datasetError(), outcome.vietmapError());
    }
}
