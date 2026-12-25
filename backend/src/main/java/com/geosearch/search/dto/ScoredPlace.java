package com.geosearch.search.dto;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.geosearch.search.model.Score;
import com.geosearch.search.model.SearchResult;
import io.swagger.v3.oas.annotations.media.Schema;

/** A place with how it was ranked, written as one flat object. */
@Schema(description = "A place with its score")
public record ScoredPlace(
        @JsonUnwrapped PlaceResult place,
        @Schema(description = "Ranking value from 0 to 1, inside the match group", example = "0.93")
        double score,
        @Schema(description = "`exact`: the whole name. `name`: every word in the name, or the house and street "
                + "that were typed. `full`: every word in name or address, where the kind of a business and the word "
                + "`đường` may be missing. `partial`: words are missing or misspelled. Your own places in better "
                + "groups come first")
        Score.MatchType match,
        @Schema(description = "What the score is made of")
        Score.Signals signals) {

    public static ScoredPlace of(SearchResult.Ranked ranked) {
        Score score = ranked.score();
        return new ScoredPlace(PlaceResult.of(ranked.result()), score.value(), score.match(), score.signals());
    }
}
