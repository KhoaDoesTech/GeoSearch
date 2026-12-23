package com.geosearch.search.model;

import com.geosearch.place.model.DisplayType;
import com.geosearch.place.model.GeoPoint;
import java.util.Comparator;
import java.util.Map;
import java.util.Set;

/**
 * A checked search.
 *
 * @param displayType with which administrative units places of the dataset are shown
 * @param circle null when places of the dataset do not have to be inside a circle
 * @param sources the sources to search, at least one unless the layers exclude the only requested one
 * @param vietmapFilters further parameters for VietMap, by their VietMap name
 * @param priority null to rank both sources by score alone
 */
public record SearchQuery(
        String text,
        SearchCriteria criteria,
        DisplayType displayType,
        Circle circle,
        Set<SearchResult.Source> sources,
        Map<String, String> vietmapFilters,
        SearchResult.Source priority,
        PriorityMode priorityMode,
        ResultLimit limit) {

    /** Only places inside this circle are wanted. */
    public record Circle(GeoPoint center, double radiusKm) {

        public boolean contains(GeoPoint point) {
            return center.distanceKmTo(point) <= radiusKm;
        }
    }

    /** What the priority source gets. */
    public enum PriorityMode {
        /** All its results come first. */
        TOP,
        /** It only comes first between equal scores. */
        TIE
    }

    public boolean searches(SearchResult.Source source) {
        return sources.contains(source);
    }

    /**
     * By score, then the nearer one. The priority source is put before everything else, or only between equal scores. A
     * stable sort keeps what is still equal in the order it came in.
     */
    public Comparator<SearchResult.Ranked> order() {
        Comparator<SearchResult.Ranked> byScore = Comparator.comparing(SearchResult.Ranked::score);
        Comparator<SearchResult.Ranked> byPriority = Comparator.comparing(
                (SearchResult.Ranked ranked) -> priority != null && ranked.result().source() != priority);
        Comparator<SearchResult.Ranked> ranking = priorityMode == PriorityMode.TOP
                ? byPriority.thenComparing(byScore)
                : byScore.thenComparing(byPriority);
        return ranking.thenComparing(
                ranked -> ranked.result().info().distance(), Comparator.nullsLast(Comparator.naturalOrder()));
    }
}
