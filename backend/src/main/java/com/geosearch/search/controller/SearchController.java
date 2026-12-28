package com.geosearch.search.controller;

import com.geosearch.common.config.WebConfig;
import com.geosearch.search.config.SearchProperties;
import com.geosearch.search.dto.AutocompleteResponse;
import com.geosearch.search.dto.SearchParameters;
import com.geosearch.search.dto.SearchResponse;
import com.geosearch.search.dto.WeightOverrides;
import com.geosearch.search.model.ScoringWeights;
import com.geosearch.search.model.SearchQuery;
import com.geosearch.search.service.SearchQueryFactory;
import com.geosearch.search.service.SearchService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Two APIs with the same search parameters and, with the configured weights, the same order of results. Only the one
 * for trying things out accepts other weights and explains the order.
 */
@RestController
@RequestMapping(path = WebConfig.API, version = WebConfig.V1)
@Tag(name = "Search", description = "Your places and VietMap in one ranked list")
public class SearchController {

    private final SearchService service;
    private final SearchQueryFactory queries;
    private final ScoringWeights weights;

    public SearchController(SearchService service, SearchQueryFactory queries, SearchProperties properties) {
        this.service = service;
        this.queries = queries;
        this.weights = properties.weights();
    }

    @Operation(summary = "Autocomplete", description = """
            The search for applications: call it while the user types and when they submit. Searches your places and \
            VietMap at the same time and returns one ranked list in the format of VietMap Autocomplete v4.

            - Debounce typing by 200 to 300 ms and send at least 2 characters.
            - Send `focus` whenever you know where the user is: nearer places rank higher.
            - Keep the order of `results` and show `display`.
            - Save `source` and `ref_id` of the chosen place. `point` is only known for your own places.
            - The other columns of your data, such as a phone number, are not in the list. Read them with \
            `GET /api/v1/dataset/places/{id}` and the `ref_id` when the user has chosen a place.
            - When a source fails, the other one still answers with status 200: check `dataset_error` and \
            `vietmap_error`.""")
    @ApiResponse(responseCode = "200", description = "The ranked list", useReturnTypeSchema = true,
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, examples = @ExampleObject(
                    name = "The first three of both sources", value = SearchExamples.AUTOCOMPLETE)))
    @GetMapping("/autocomplete")
    public AutocompleteResponse autocomplete(@ParameterObject SearchParameters parameters) {
        SearchQuery query = queries.create(parameters);
        return AutocompleteResponse.of(query.text(), service.search(query));
    }

    @Operation(summary = "Search with scores", description = """
            The same search as autocomplete, with the `score`, `match` and `signals` of every result, to understand and \
            tune the ranking. Weights sent here only change this request. Applications should use autocomplete.""")
    @ApiResponse(responseCode = "200", description = "The ranked list with scores", useReturnTypeSchema = true,
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, examples = @ExampleObject(
                    name = "The first three of both sources", value = SearchExamples.SEARCH)))
    @GetMapping("/search")
    public SearchResponse search(@ParameterObject SearchParameters parameters,
            @ParameterObject WeightOverrides overrides) {
        SearchQuery query = queries.create(parameters, overrides);
        return SearchResponse.of(query.text(), service.search(query), query.criteria().weights());
    }

    @Operation(operationId = "getWeights", summary = "Default weights", description = """
            The weights of the server, used by autocomplete and by a search that sends no weights. They are set with \
            `geosearch.weights.*`, for example the environment variable `GEOSEARCH_WEIGHTS_TEXT`.""")
    @GetMapping("/search/weights")
    public ScoringWeights weights() {
        return weights;
    }
}
