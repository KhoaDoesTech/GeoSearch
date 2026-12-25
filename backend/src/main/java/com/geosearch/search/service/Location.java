package com.geosearch.search.service;

import com.geosearch.geography.model.AdminAreas;
import com.geosearch.geography.model.Agreement;
import com.geosearch.geography.model.Boundary;
import com.geosearch.place.model.GeoPoint;
import com.geosearch.place.model.Place;

/**
 * Where a place is, as far as both sources know it: VietMap Autocomplete returns no coordinates.
 *
 * @param distanceKm from the focus as VietMap measures it, null without one
 */
record Location(AdminAreas areas, Double distanceKm) {

    /**
     * VietMap takes the straight line between two positions in degrees. In Hà Nội that is 7% more than the distance on
     * the Earth from east to west.
     */
    private static final double VIETMAP_KM_PER_DEGREE = 111.352;
    /** Large places are that far from one of their entrances. */
    private static final double SAME_PLACE_KM = 0.2;
    /** Further away, a place in another direction is often as far from the focus. */
    private static final double NEAR_KM = 30;

    static Location of(Place place, GeoPoint focus) {
        GeoPoint point = place.point();
        return new Location(place.address().areas(), focus == null ? null
                : VIETMAP_KM_PER_DEGREE * Math.hypot(point.lat() - focus.lat(), point.lng() - focus.lng()));
    }

    Agreement province(Location other) {
        return areas.compare(other.areas, Boundary.PROVINCE);
    }

    Agreement ward(Location other) {
        Agreement ward = areas.compare(other.areas, Boundary.WARD);
        return ward == Agreement.UNKNOWN && areas.compare(other.areas, Boundary.DISTRICT) == Agreement.DIFFERENT
                ? Agreement.DIFFERENT
                : ward;
    }

    /** How much further from the focus one of them is than the other, null without a focus. */
    Double gap(Location other) {
        return distanceKm == null || other.distanceKm == null ? null : Math.abs(distanceKm - other.distanceKm);
    }

    Agreement distance(Location other) {
        Double gap = gap(other);
        if (gap == null) {
            return Agreement.UNKNOWN;
        }
        return gap > SAME_PLACE_KM ? Agreement.DIFFERENT : distanceKm > NEAR_KM ? Agreement.UNKNOWN : Agreement.SAME;
    }

    boolean isElsewhere(Location other) {
        return ward(other) == Agreement.DIFFERENT || distance(other) == Agreement.DIFFERENT;
    }

    /** Whether one place can be at both. The wards along a street are often confused, so a distance says more. */
    boolean canBe(Location other) {
        Agreement distance = distance(other);
        return (distance == Agreement.UNKNOWN ? ward(other) : distance) != Agreement.DIFFERENT;
    }
}
