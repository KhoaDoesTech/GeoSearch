package com.geosearch.place.model;

import com.geosearch.geography.model.Address;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * One row of the data, a place or one of its names. The fields are what the search uses, {@code payload} holds every column.
 */
public record Place(String id, String name, Address address, GeoPoint point, Map<String, String> payload) {

    /** The rows of each id together, in the order of their first row. */
    public static Map<String, List<Place>> byId(List<Place> places) {
        return places.stream().collect(Collectors.groupingBy(Place::id, LinkedHashMap::new, Collectors.toList()));
    }
}
