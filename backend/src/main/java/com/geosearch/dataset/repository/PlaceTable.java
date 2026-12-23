package com.geosearch.dataset.repository;

import com.geosearch.common.exception.ApiException;
import com.geosearch.common.exception.ErrorCode;
import com.geosearch.common.util.Decimals;
import com.geosearch.dataset.model.PlaceColumn;
import com.geosearch.place.model.Place;
import java.math.BigDecimal;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Which column of a database table holds what of a place.
 *
 * @param known the column of each field the search reads that the table has
 * @param others the other columns by their {@link PlaceColumn#key}
 * @param payload the column that keeps the rest, null without one
 * @param numericIds whether the id column holds numbers
 */
record PlaceTable(String name, Map<PlaceColumn, String> known, Map<String, String> others, String payload,
        boolean numericIds, String quote) {

    private static final String PAYLOAD = "payload";
    private static final Set<Integer> NUMERIC =
            Set.of(Types.TINYINT, Types.SMALLINT, Types.INTEGER, Types.BIGINT, Types.NUMERIC, Types.DECIMAL);
    /** Taken from the place itself. The other fields come from the columns that were sent. */
    private static final Set<PlaceColumn> OF_THE_PLACE =
            EnumSet.of(PlaceColumn.ID, PlaceColumn.NAME, PlaceColumn.LAT, PlaceColumn.LNG, PlaceColumn.POINT);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /**
     * @param quote what the database puts around names, blank for nothing
     * @throws ApiException when it lacks a column that is needed
     */
    static PlaceTable of(String table, ResultSetMetaData metadata, String quote) throws SQLException {
        List<String> names = new ArrayList<>();
        for (int i = 1; i <= metadata.getColumnCount(); i++) {
            names.add(metadata.getColumnLabel(i));
        }
        Map<PlaceColumn, String> known = new LinkedHashMap<>();
        PlaceColumn.positions(names).forEach((field, position) -> known.put(field, names.get(position)));
        if (!known.containsKey(PlaceColumn.ID) || !known.containsKey(PlaceColumn.NAME)
                || !(known.containsKey(PlaceColumn.POINT)
                        || known.containsKey(PlaceColumn.LAT) && known.containsKey(PlaceColumn.LNG))) {
            throw new ApiException(ErrorCode.INVALID_DATA,
                    "The table " + table + " needs the columns id, name and either lat and lng or point");
        }
        String payload = names.stream().filter(PAYLOAD::equalsIgnoreCase).findFirst().orElse(null);
        Map<String, String> others = names.stream()
                .filter(name -> !known.containsValue(name) && !name.equals(payload))
                .collect(Collectors.toMap(PlaceColumn::key, name -> name, (first, second) -> first));
        boolean numericIds = NUMERIC.contains(metadata.getColumnType(names.indexOf(known.get(PlaceColumn.ID)) + 1));
        return new PlaceTable(table, known, others, payload, numericIds, quote.strip());
    }

    String id() {
        return known.get(PlaceColumn.ID);
    }

    String placeName() {
        return known.get(PlaceColumn.NAME);
    }

    String quoted(String column) {
        return quote.isEmpty() ? column : quote + column.replace(quote, quote + quote) + quote;
    }

    /** The id as the table holds it, where numbers are compared as numbers: "007" is 7. Empty when it cannot. */
    Optional<String> storedId(String id) {
        if (!numericIds) {
            return Optional.of(id.strip());
        }
        try {
            return Optional.of(Decimals.plain(new BigDecimal(id.strip())));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    String requireStoredId(String id) {
        return storedId(id).orElseThrow(() -> new ApiException(ErrorCode.INVALID_DATA,
                "Id " + id + " is not a number, as the id column of " + name + " needs"));
    }

    /** The rows to write for the places, by id as the table holds it. */
    Map<String, List<Map<String, Object>>> rowsById(List<Place> places) {
        Set<String> unknown = new LinkedHashSet<>();
        Map<String, List<Map<String, Object>>> rows = new LinkedHashMap<>();
        for (Place place : places) {
            String id = requireStoredId(place.id());
            rows.computeIfAbsent(id, key -> new ArrayList<>(1)).add(row(id, place, unknown));
        }
        if (!unknown.isEmpty()) {
            throw new ApiException(ErrorCode.INVALID_DATA, "The table " + name + " has no column "
                    + String.join(", ", unknown) + ". Add them, or a column payload of type jsonb to keep other "
                    + "columns");
        }
        return rows;
    }

    /** @param unknown takes the columns that the table has no place for */
    private Map<String, Object> row(String id, Place place, Set<String> unknown) {
        Map<String, Object> row = new LinkedHashMap<>();
        put(row, PlaceColumn.ID, id);
        put(row, PlaceColumn.NAME, place.name());
        put(row, PlaceColumn.LAT, BigDecimal.valueOf(place.point().lat()));
        put(row, PlaceColumn.LNG, BigDecimal.valueOf(place.point().lng()));
        put(row, PlaceColumn.POINT, place.point().toString());

        List<String> sent = List.copyOf(place.payload().keySet());
        Map<String, PlaceColumn> fields = new LinkedHashMap<>();
        PlaceColumn.positions(sent).forEach((field, position) -> fields.put(sent.get(position), field));
        Map<String, String> extra = new LinkedHashMap<>();
        place.payload().forEach((column, value) -> {
            PlaceColumn field = fields.get(column);
            if (OF_THE_PLACE.contains(field)) {
                return;
            }
            String target = known.containsKey(field) ? known.get(field) : others.get(PlaceColumn.key(column));
            if (target != null) {
                row.put(target, value.isEmpty() ? null : value);
            } else {
                extra.put(column, value);
            }
        });
        if (!extra.isEmpty()) {
            if (payload == null) {
                unknown.addAll(extra.keySet());
            } else {
                row.put(payload, JSON.writeValueAsString(extra));
            }
        }
        return row;
    }

    private void put(Map<String, Object> row, PlaceColumn field, Object value) {
        if (known.containsKey(field)) {
            row.put(known.get(field), value);
        }
    }

    /** The record with the members of its payload column as columns of their own. The table's columns count first. */
    static Map<String, Object> expanded(Map<String, Object> record) {
        String column = record.keySet().stream().filter(PAYLOAD::equalsIgnoreCase).findFirst().orElse(null);
        if (column == null) {
            return record;
        }
        if (record.get(column) == null) {
            Map<String, Object> others = new LinkedHashMap<>(record);
            others.remove(column);
            return others;
        }
        if (!(record.get(column) instanceof String text)) {
            return record;
        }
        Map<String, Object> extra;
        try {
            extra = JSON.readValue(text, new TypeReference<LinkedHashMap<String, Object>>() {
            });
        } catch (JacksonException e) {
            // Not a JSON object: a column like any other.
            return record;
        }
        Map<String, Object> all = new LinkedHashMap<>(record);
        all.remove(column);
        if (extra == null) {
            // The JSON null.
            return all;
        }
        Set<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        names.addAll(all.keySet());
        extra.forEach((name, value) -> {
            if (names.add(name)) {
                all.put(name, value instanceof Map<?, ?> || value instanceof List<?>
                        ? JSON.writeValueAsString(value)
                        : value);
            }
        });
        return all;
    }
}
