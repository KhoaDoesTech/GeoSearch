package com.geosearch.dataset.model;

import java.text.Normalizer;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The columns the search reads, by the names a file or table can give them. Every other column is only kept in the
 * payload.
 */
public enum PlaceColumn {

    ID("id", "ma"),
    NAME("name", "ten"),
    ADDRESS("address", "diachi"),
    POINT("point", "coordinates", "toado"),
    LAT("lat", "latitude", "vido"),
    LNG("lng", "lon", "long", "longitude", "kinhdo"),
    CITY_ID("cityid"),
    DIST_ID("distid"),
    WARD_ID("wardid");

    /** Accents, spaces, "_" and "-". */
    private static final Pattern IGNORED = Pattern.compile("[\\p{M}\\s\\h_-]+");

    private final List<String> aliases;

    PlaceColumn(String... aliases) {
        this.aliases = List.of(aliases);
    }

    /** A column name as it is compared: "Toạ độ", "toa_do" and "ToaDo" are one. */
    public static String key(String column) {
        String decomposed = Normalizer.normalize(column.toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        return IGNORED.matcher(decomposed).replaceAll("").replace('đ', 'd');
    }

    /** The position of each known column among these names. Of several names for one column, the first alias counts. */
    public static Map<PlaceColumn, Integer> positions(List<String> columns) {
        List<String> keys = columns.stream().map(PlaceColumn::key).toList();
        Map<PlaceColumn, Integer> positions = new EnumMap<>(PlaceColumn.class);
        for (PlaceColumn column : values()) {
            for (String alias : column.aliases) {
                int position = keys.indexOf(alias);
                if (position >= 0) {
                    positions.put(column, position);
                    break;
                }
            }
        }
        return positions;
    }
}
