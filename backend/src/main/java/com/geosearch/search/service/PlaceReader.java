package com.geosearch.search.service;

import com.geosearch.geography.model.Address;
import com.geosearch.geography.model.AdminAreas;
import com.geosearch.geography.model.Boundary;
import com.geosearch.geography.service.AdminDirectory;
import com.geosearch.place.model.Place;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.util.List;

/** Keeps what it read, because it takes longer than comparing, and the next search often has only one more letter. */
final class PlaceReader {

    // Together about 30 MB.
    private static final int MOST_PLACES = 5_000;
    private static final int MOST_AREAS = 2_000;
    private static final int MOST_UNITS = 5_000;
    private static final int MOST_BRANDS = 1_000;

    private final AdminDirectory directory;
    // They are compared by identity, and a place is forgotten when it is gone.
    private final Cache<Place, List<ReadPlace>> places = Caffeine.newBuilder().weakKeys().maximumSize(MOST_PLACES).build();
    private final Cache<AdminAreas, NameComparison.Units> units =
            Caffeine.newBuilder().weakKeys().maximumSize(MOST_AREAS).build();
    private final Cache<Boundary, NameComparison.Unit> unitNames =
            Caffeine.newBuilder().weakKeys().maximumSize(MOST_UNITS).build();
    private final Cache<List<String>, PlaceName> brands = Caffeine.newBuilder().maximumSize(MOST_BRANDS).build();

    PlaceReader(AdminDirectory directory) {
        this.directory = directory;
    }

    /** The first one is the name as it is written. */
    List<ReadPlace> ofDataset(Place place) {
        return places.get(place, one -> ReadPlace.ofDataset(
                one.name(), streetsOf(one.address()), unitsOf(one.address().areas())));
    }

    private List<Street> streetsOf(Address address) {
        return AdminDirectory.partsBeforeUnits(address).stream()
                .map(part -> Street.of(part, directory.unitsNamed(part, address.areas()))).toList();
    }

    ReadPlace ofVietmap(String name, AdminAreas areas) {
        return ReadPlace.ofVietmap(name, unitsOf(areas));
    }

    PlaceName ofBrand(List<String> words) {
        return brands.get(words, some -> PlaceName.of(String.join(" ", some)));
    }

    private NameComparison.Units unitsOf(AdminAreas areas) {
        return units.get(areas,
                some -> NameComparison.Units.of(some, unit -> unitNames.get(unit, NameComparison.Unit::of)));
    }
}
