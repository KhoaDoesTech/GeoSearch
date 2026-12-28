package com.geosearch.place.model;

import com.geosearch.common.util.TextNormalizer;
import com.geosearch.geography.model.Boundary;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Collections;
import java.util.List;

/**
 * A place in the format of VietMap Autocomplete v4, with the same field names in snake_case. Places of the dataset use
 * it too, so that a client can show both in the same way. What a source does not know is empty.
 *
 * @param refId to ask the Place API of VietMap for details
 * @param distance from the focus in km, null without a focus
 * @param display name and address in one text
 * @param dataOld the place with the administrative units before the merger of 2025, only for display_type 5
 * @param dataNew the place with the units after the merger, only for display_type 6
 */
public record PlaceInfo(
        String refId, Double distance, String address, String name, String display, List<Boundary> boundaries,
        List<String> categories, List<EntryPoint> entryPoints, PlaceInfo dataOld, PlaceInfo dataNew) {

    @Schema(description = "An entrance of a large place, from VietMap")
    public record EntryPoint(
            @Schema(nullable = true, description = "VietMap id of the entrance for the VietMap Place API") String refId,
            @Schema(description = "Name of the entrance", example = "Cổng 1") String name) {
    }

    PlaceInfo withVariants(PlaceInfo dataOld, PlaceInfo dataNew) {
        return new PlaceInfo(
                refId, distance, address, name, display, boundaries, categories, entryPoints, dataOld, dataNew);
    }

    /** This place of the dataset, with the fields that only its VietMap twin has. The twin can lack a variant. */
    public PlaceInfo completedBy(PlaceInfo twin) {
        if (twin == null) {
            return this;
        }
        return new PlaceInfo(twin.refId, distance, address, name, display,
                boundaries.isEmpty() ? twin.boundaries : boundaries, twin.categories, twin.entryPoints,
                dataOld == null ? twin.dataOld : dataOld.completedBy(twin.dataOld),
                dataNew == null ? twin.dataNew : dataNew.completedBy(twin.dataNew));
    }

    /** Only the name without an address. A text that the other one already has is not repeated. */
    public static String display(String name, String address) {
        List<String> nameWords = TextNormalizer.words(name);
        List<String> addressWords = TextNormalizer.words(address);
        if (Collections.indexOfSubList(nameWords, addressWords) >= 0) {
            return name;
        }
        return Collections.indexOfSubList(addressWords, nameWords) == 0 ? address : name + ", " + address;
    }
}
