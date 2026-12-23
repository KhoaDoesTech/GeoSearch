package com.geosearch.place.model;

import com.geosearch.geography.model.Address;
import java.util.Map;

/**
 * One row of the data, a place or one of its names. The fields are what the search uses, {@code payload} holds every column.
 */
public record Place(String id, String name, Address address, GeoPoint point, Map<String, String> payload) {
}
