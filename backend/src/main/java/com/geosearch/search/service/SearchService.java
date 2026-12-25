package com.geosearch.search.service;

import com.geosearch.common.util.TextNormalizer;
import com.geosearch.geography.model.AdminAreas;
import com.geosearch.geography.service.AdminDirectory;
import com.geosearch.place.model.Place;
import com.geosearch.search.engine.PlaceSearchEngine;
import com.geosearch.search.model.NamePrefixes;
import com.geosearch.search.model.PlaceText;
import com.geosearch.search.model.Score;
import com.geosearch.search.model.SearchCriteria;
import com.geosearch.search.model.SearchOutcome;
import com.geosearch.search.model.SearchQuery;
import com.geosearch.search.model.SearchResult;
import com.geosearch.vietmap.client.VietmapClient;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class SearchService {

    private static final Logger log = LoggerFactory.getLogger(SearchService.class);
    /** How much of the words an own place needs, compared with the best result of either source. */
    private static final double ENOUGH_WORDS = 0.6;
    private static final double GOOD_PART = 0.5;

    private final PlaceSearchEngine engine;
    private final VietmapClient vietmap;
    private final AdminDirectory directory;
    private final PlaceReader reader;

    public SearchService(PlaceSearchEngine engine, VietmapClient vietmap, AdminDirectory directory) {
        this.engine = engine;
        this.vietmap = vietmap;
        this.directory = directory;
        this.reader = new PlaceReader(directory);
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
            if (query.searches(SearchResult.Source.DATASET) && engine.lacksPlaces()) {
                datasetError = "The places are not loaded, see the status of the dataset.";
            }
        } catch (RuntimeException e) {
            log.error("Dataset search failed", e);
            own = new PlaceSearchEngine.Matches(criteria.equalWordWeights(), List.of());
            datasetError = "Dataset search failed.";
        }
        VietmapClient.Response external = call.join();

        List<DuplicateMerger.Line> others = rank(external, criteria, own.wordWeights());
        List<PlaceSearchEngine.Hit> hits = withoutNoise(own.hits(), others, criteria.words());
        List<SearchResult.Ranked> results =
                RankedList.of(DuplicateMerger.merge(shown(hits, others, query), others), query.order());
        long vietmapTotal = results.stream()
                .filter(ranked -> ranked.result().source() == SearchResult.Source.VIETMAP)
                .count();
        return new SearchOutcome(query.limit().apply(results),
                new SearchOutcome.Total(hits.size(), vietmapTotal), datasetError, external.error());
    }

    /**
     * The places of the dataset without those that miss words and match far less than the best result. The limit is low,
     * because a typing error can cost words too. A place whose name is a good part of the query, or whose whole
     * address was typed, always stays: it can miss the rest only for having no district in its address.
     */
    private static List<PlaceSearchEngine.Hit> withoutNoise(
            List<PlaceSearchEngine.Hit> hits, List<DuplicateMerger.Line> others, List<String> words) {
        double best = Stream.concat(hits.stream().map(PlaceSearchEngine.Hit::score),
                        others.stream().map(other -> other.ranked().score()))
                .mapToDouble(score -> score.signals().text()).max().orElse(0);
        return hits.stream()
                .filter(hit -> hit.score().match() != Score.MatchType.PARTIAL
                        || hit.score().signals().text() >= ENOUGH_WORDS * best
                        || hit.score().signals().phrase() >= GOOD_PART
                        || hasWholeAddress(words, hit.place()))
                .toList();
    }

    /** One word is not enough, it can be anything. */
    private static boolean hasWholeAddress(List<String> words, Place place) {
        List<String> address = TextNormalizer.searchWords(place.address().text());
        return address.size() > 1 && Collections.indexOfSubList(words, address) >= 0;
    }

    /**
     * The places of the dataset that can end up in the list, in their order: the first ones, and of the others those that
     * VietMap can have returned too. Comparing names takes time, and a common name matches hundreds of places.
     */
    private List<DuplicateMerger.Own> shown(
            List<PlaceSearchEngine.Hit> hits, List<DuplicateMerger.Line> others, SearchQuery query) {
        List<Location> locations = others.stream().map(DuplicateMerger.Line::location).distinct().toList();
        List<DuplicateMerger.Own> shown = new ArrayList<>();
        for (PlaceSearchEngine.Hit hit : hits) {
            Location location = Location.of(hit.place(), query.criteria().focus());
            boolean canBeInBoth = locations.stream().anyMatch(location::canBe);
            if (canBeInBoth || shown.size() < query.limit().size()) {
                List<List<ReadPlace>> names = canBeInBoth ? namesOf(hit.place()) : List.of();
                shown.add(new DuplicateMerger.Own(new SearchResult.Ranked(
                        SearchResult.dataset(hit.place(), hit.distanceKm(), query.displayType()), hit.score()),
                        hit.place().address().text(), location,
                        names.stream().flatMap(List::stream).toList(), brandsOf(names)));
            }
        }
        return shown;
    }

    /** A place can have several rows, one for each of its names. */
    private List<List<ReadPlace>> namesOf(Place place) {
        List<Place> rows = engine.find(place.id());
        return (rows.contains(place) ? rows : List.of(place)).stream().map(reader::ofDataset).toList();
    }

    private List<PlaceName> brandsOf(List<List<ReadPlace>> names) {
        NamePrefixes prefixes = engine.namePrefixes();
        return names.stream().flatMap(List::stream).map(ReadPlace::searchWords).distinct()
                .map(words -> reader.ofBrand(prefixes.commonStartOf(words)))
                // Many places also start with a kind of business.
                .filter(start -> start.size() > start.lengthOfKind())
                .toList();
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
     * provinces use the same ones, 13 was Hải Phòng and is Đà Nẵng now. Like own places, they are found by the names of
     * their area before and after the merger, whichever of them is shown.
     */
    private List<DuplicateMerger.Line> rank(
            VietmapClient.Response response, SearchCriteria criteria, double[] wordWeights) {
        NamePrefixes prefixes = engine.namePrefixes();
        return response.places().stream()
                .map(place -> {
                    AdminAreas areas = directory.areasOf(place.boundaries());
                    PlaceText text = PlaceText.of(criteria.asTyped(place.name()), place.address(), areas.names());
                    return new DuplicateMerger.Line(new SearchResult.Ranked(SearchResult.vietmap(place), criteria.score(
                            text, prefixes.startsOf(text.name()), wordWeights, place.distance(), criteria.wanted())),
                            new Location(areas, place.distance()), reader.ofVietmap(place.name(), areas));
                })
                .toList();
    }
}
