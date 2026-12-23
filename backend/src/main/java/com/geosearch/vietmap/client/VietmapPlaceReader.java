package com.geosearch.vietmap.client;

import com.geosearch.geography.model.Boundary;
import com.geosearch.place.model.PlaceInfo;
import java.util.List;
import java.util.function.Function;
import tools.jackson.databind.JsonNode;

/** Reads the results of VietMap. Nothing about them is certain, a missing or unexpected value counts as unknown. */
final class VietmapPlaceReader {

    private VietmapPlaceReader() {
    }

    /**
     * The results that have something to show.
     *
     * @param focused whether a focus was sent, without one the distance of VietMap means nothing
     */
    static List<PlaceInfo> read(List<JsonNode> results, boolean focused) {
        return results.stream()
                .map(result -> place(result, focused))
                .filter(place -> !place.name().isBlank() || !place.address().isBlank())
                .toList();
    }

    private static PlaceInfo place(JsonNode json, boolean focused) {
        JsonNode distance = json.path("distance");
        String address = text(json, "address");
        String name = text(json, "name");
        String display = text(json, "display");
        return new PlaceInfo(
                refId(json),
                focused && distance.isNumber() ? distance.asDouble() : null,
                address,
                name,
                display.isBlank() ? PlaceInfo.display(name, address) : display,
                list(json, "boundaries", VietmapPlaceReader::boundary),
                list(json, "categories", category -> category.asString("")),
                list(json, "entry_points", entry -> new PlaceInfo.EntryPoint(refId(entry), text(entry, "name"))),
                variant(json, "data_old", focused),
                variant(json, "data_new", focused));
    }

    /** The same place with the old or the new administrative units, null when VietMap did not send it. */
    private static PlaceInfo variant(JsonNode json, String field, boolean focused) {
        JsonNode variant = json.path(field);
        return variant.isObject() ? place(variant, focused) : null;
    }

    private static Boundary boundary(JsonNode json) {
        return new Boundary(json.path("type").asInt(-1), json.path("id").asInt(-1), text(json, "name"),
                text(json, "prefix"), text(json, "full_name"));
    }

    private static <T> List<T> list(JsonNode json, String field, Function<JsonNode, T> reader) {
        JsonNode values = json.path(field);
        return values.isArray() ? values.valueStream().map(reader).toList() : List.of();
    }

    private static String refId(JsonNode json) {
        String refId = text(json, "ref_id");
        return refId.isEmpty() ? null : refId;
    }

    private static String text(JsonNode json, String field) {
        return json.path(field).asString("");
    }
}
