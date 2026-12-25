package com.geosearch.geography.model;

import java.util.List;

/**
 * The address of a place of the dataset.
 *
 * @param text as it is in the file, can be empty
 * @param street the text without the administrative units
 * @param old whether the text uses the units before the merger of 2025
 */
public record Address(String text, String street, AdminAreas areas, boolean old) {

    public static Address of(String text) {
        return new Address(text, text, AdminAreas.UNKNOWN, false);
    }

    public List<Boundary> writtenUnits() {
        return old ? areas.old() : areas.current();
    }

    /** The address with these units, or as it is in the file when there are none. */
    public String with(List<Boundary> units) {
        if (units.isEmpty()) {
            return text;
        }
        String names = AdminAreas.names(units);
        return street.isBlank() ? names : street + ", " + names;
    }

}
