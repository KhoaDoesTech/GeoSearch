package com.geosearch.search.model;

import com.fasterxml.jackson.annotation.JsonValue;
import com.geosearch.place.model.DisplayType;
import com.geosearch.place.model.Place;
import com.geosearch.place.model.PlaceInfo;
import java.util.Locale;
import java.util.Map;

/**
 * One place of the merged list: the fields of VietMap Autocomplete v4 for both sources, and what only the places of the
 * dataset have.
 *
 * @param id of the place in the dataset, null for VietMap results
 * @param point "lat,lng", null for VietMap results because Autocomplete returns no coordinates
 * @param payload all columns of the dataset, null for VietMap results
 */
public record SearchResult(
        Source source, String id, PlaceInfo info, String point, Map<String, String> payload) {

    /** Where a result comes from. */
    public enum Source {
        DATASET, VIETMAP;

        @JsonValue
        public String code() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** A result with how it was ranked. */
    public record Ranked(SearchResult result, Score score) {
    }

    public static SearchResult dataset(Place place, Double distanceKm, DisplayType format) {
        // To 0.1 m. More digits would only say how the distance was calculated.
        Double distance = distanceKm == null ? null : Math.round(distanceKm * 10_000) / 10_000.0;
        return new SearchResult(Source.DATASET, place.id(), format.describe(place, distance),
                place.point().toString(), place.payload());
    }

    public static SearchResult vietmap(PlaceInfo place) {
        return new SearchResult(Source.VIETMAP, null, place, null, null);
    }

    public SearchResult completedBy(SearchResult twin) {
        return new SearchResult(source, id, info.completedBy(twin.info), point, payload);
    }
}
