package com.geosearch.place.model;

import com.geosearch.geography.model.Address;
import com.geosearch.geography.model.Boundary;
import java.util.List;

/** The parameter display_type of VietMap: with which administrative units a place is shown. */
public enum DisplayType {
    NEW("1"),
    OLD("2"),
    /** VietMap follows what was typed. A place of the dataset stays as the data has it. */
    AS_WRITTEN("3"),
    /** The new units, and the old ones in data_old. */
    NEW_AND_OLD("5"),
    /** The old units, and the new ones in data_new. */
    OLD_AND_NEW("6");

    private final String code;

    DisplayType(String code) {
        this.code = code;
    }

    public String code() {
        return code;
    }

    /** A place of the dataset in this format. */
    public PlaceInfo describe(Place place, Double distance) {
        Address address = place.address();
        List<Boundary> current = address.areas().current();
        List<Boundary> old = address.areas().old();
        return switch (this) {
            case NEW -> info(place, distance, address.with(current), current);
            case OLD -> info(place, distance, address.with(old), old);
            case AS_WRITTEN -> info(place, distance, address.text(), address.writtenUnits());
            case NEW_AND_OLD -> NEW.describe(place, distance)
                    .withVariants(old.isEmpty() ? null : OLD.describe(place, distance), null);
            case OLD_AND_NEW -> OLD.describe(place, distance)
                    .withVariants(null, current.isEmpty() ? null : NEW.describe(place, distance));
        };
    }

    private static PlaceInfo info(Place place, Double distance, String address, List<Boundary> units) {
        return new PlaceInfo(null, distance, address, place.name(), PlaceInfo.display(place.name(), address), units,
                List.of(), List.of(), null, null);
    }
}
