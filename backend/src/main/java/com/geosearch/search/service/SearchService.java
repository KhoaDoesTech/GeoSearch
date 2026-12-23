package com.geosearch.search.service;

import com.geosearch.common.util.TextNormalizer;
import com.geosearch.search.engine.PlaceSearchEngine;
import com.geosearch.search.model.NamePrefixes;
import com.geosearch.search.model.PlaceText;
import com.geosearch.search.model.SearchCriteria;
import com.geosearch.search.model.SearchOutcome;
import com.geosearch.search.model.SearchQuery;
import com.geosearch.search.model.SearchResult;
import com.geosearch.vietmap.client.VietmapClient;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Searches the requested sources at the same time and merges their places into one ranked list. */
@Service
public class SearchService {

    private static final Logger log = LoggerFactory.getLogger(SearchService.class);

    private final PlaceSearchEngine engine;
    private final VietmapClient vietmap;

    public SearchService(PlaceSearchEngine engine, VietmapClient vietmap) {
        this.engine = engine;
        this.vietmap = vietmap;
    }

    public SearchOutcome search(SearchQuery query) {
        SearchCriteria criteria = query.criteria();
        // VietMap is asked first, so that the dataset is searched while it answers.
        CompletableFuture<VietmapClient.Response> call = askVietmap(query);

        PlaceSearchEngine.Matches own;
        String datasetError = null;
        try {
            // Without places of the dataset the engine still tells how rare the words are, to score VietMap results.
            own = query.searches(SearchResult.Source.DATASET)
                    ? engine.search(criteria, query.circle())
                    : new PlaceSearchEngine.Matches(engine.wordWeights(criteria), List.of());
        } catch (RuntimeException e) {
            log.error("Dataset search failed", e);
            own = new PlaceSearchEngine.Matches(criteria.equalWordWeights(), List.of());
            datasetError = "Dataset search failed.";
        }
        VietmapClient.Response external = call.join();

        List<SearchResult.Ranked> others = rank(external, criteria, own.wordWeights());
        List<SearchResult.Ranked> dataset = shown(own.hits(), others, query.limit().size())
                .map(hit -> new SearchResult.Ranked(
                        SearchResult.dataset(hit.place(), hit.distanceKm(), query.displayType()), hit.score()))
                .toList();
        List<SearchResult.Ranked> results = DuplicateMerger.merge(dataset, others).stream()
                .sorted(query.order())
                .toList();
        long vietmapTotal = results.stream()
                .filter(ranked -> ranked.result().source() == SearchResult.Source.VIETMAP)
                .count();
        return new SearchOutcome(query.limit().apply(results),
                new SearchOutcome.Total(own.hits().size(), vietmapTotal), datasetError, external.error());
    }

    /**
     * The places of the dataset that can end up in the list, in their order. Turning a place into a result takes time,
     * and a common name matches hundreds of them: only the first ones can be returned, and only one with a name that a
     * VietMap result starts with can be its twin.
     */
    private static Stream<PlaceSearchEngine.Hit> shown(
            List<PlaceSearchEngine.Hit> hits, List<SearchResult.Ranked> others, int size) {
        List<List<String>> otherTexts = others.stream()
                .map(other -> other.result().info())
                .map(info -> TextNormalizer.searchWords(info.name() + " " + info.address()))
                .toList();
        return IntStream.range(0, hits.size())
                .filter(i -> i < size || startsOne(hits.get(i).text().name(), otherTexts))
                .mapToObj(hits::get);
    }

    private static boolean startsOne(List<String> name, List<List<String>> texts) {
        return texts.stream()
                .anyMatch(text -> text.size() >= name.size() && text.subList(0, name.size()).equals(name));
    }

    /** A source that was not asked for is not called, which for VietMap also saves quota. */
    private CompletableFuture<VietmapClient.Response> askVietmap(SearchQuery query) {
        return query.searches(SearchResult.Source.VIETMAP)
                ? vietmap.search(query.text(), query.criteria().focus(), query.vietmapFilters())
                : CompletableFuture.completedFuture(new VietmapClient.Response(List.of(), null));
    }

    /**
     * VietMap returns no score, so its results are scored here in the same way as the places of the dataset. They are
     * all in the wanted area, because VietMap filters by it. Comparing the ids again would be wrong: the old and the new
     * provinces use the same ones, 13 was Hải Phòng and is Đà Nẵng now.
     */
    private List<SearchResult.Ranked> rank(
            VietmapClient.Response response, SearchCriteria criteria, double[] wordWeights) {
        NamePrefixes prefixes = engine.namePrefixes();
        return response.places().stream()
                .map(place -> {
                    PlaceText text = PlaceText.of(place.name(), place.address());
                    return new SearchResult.Ranked(SearchResult.vietmap(place), criteria.score(
                            text, prefixes.startsOf(text.name()), wordWeights, place.distance(), criteria.wanted()));
                })
                .toList();
    }
}
