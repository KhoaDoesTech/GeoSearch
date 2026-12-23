package com.geosearch.dataset.importer;

import com.geosearch.common.exception.ApiException;
import com.geosearch.common.exception.ErrorCode;
import com.geosearch.common.io.JsonReader;
import com.geosearch.common.io.Table;
import com.geosearch.common.io.TableReader;
import com.geosearch.common.io.TableReaders;
import com.geosearch.common.util.FreeMemory;
import com.geosearch.dataset.model.PlaceColumn;
import com.geosearch.geography.model.Address;
import com.geosearch.geography.service.AdminDirectory;
import com.geosearch.place.model.GeoPoint;
import com.geosearch.place.model.Payload;
import com.geosearch.place.model.Place;
import io.swagger.v3.oas.annotations.media.Schema;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Turns rows into places: those of a .xlsx or .csv file, whose first row holds the column names, or the records of JSON
 * or of a database. Id, Name and a position are required: the columns Point ("lat,lng") or Lat and Lng. Address is
 * optional, as are the ids of VietMap CityId, DistId and WardId for sources whose address does not name the province,
 * district or ward. See {@link PlaceColumn} for the other names that are understood. Every column goes into the payload.
 */
public final class PlaceImporter {

    private static final Pattern DECIMAL_COMMA = Pattern.compile("\\s*[+-]?[0-9]+,[0-9]+\\s*");
    private static final int SHOWN_COLUMNS = 20;

    private final AdminDirectory directory;
    private final TableReader.Limits limits;

    /** @param row as a spreadsheet shows it, or the position of a record counted from 1 */
    @Schema(name = "SkippedRow")
    public record Skipped(
            @Schema(description = "Row as a spreadsheet shows it, or position of a JSON record from 1", example = "7")
            int row,
            @Schema(example = "Name is empty") String reason) {
    }

    /** @param skipped the rows that could not be used, in their order */
    public record Result(List<Place> places, List<Skipped> skipped) {
    }

    /**
     * Where the values of rows are.
     *
     * @param positions of the columns the search reads
     * @param named positions of all columns that have a name
     * @param names of those, which the payloads of all rows share
     */
    private record Layout(Map<PlaceColumn, Integer> positions, int[] named, String[] names) {

        static Layout of(List<String> columns) {
            TreeSet<String> seen = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
            for (String column : columns) {
                if (!column.isEmpty() && !seen.add(column)) {
                    throw new ApiException(ErrorCode.INVALID_DATA, "There is more than one column named " + column);
                }
            }
            int[] named = IntStream.range(0, columns.size()).filter(i -> !columns.get(i).isEmpty()).toArray();
            return new Layout(PlaceColumn.positions(columns), named,
                    IntStream.of(named).mapToObj(columns::get).toArray(String[]::new));
        }

        /** Empty without the column. */
        String value(Table.Row row, PlaceColumn column) {
            Integer position = positions.get(column);
            return position == null ? "" : cell(row, position);
        }

        Payload payload(Table.Row row) {
            return new Payload(names, IntStream.of(named).mapToObj(i -> cell(row, i)).toArray(String[]::new));
        }

        /**
         * The row with latitude and longitude in the right order, because programs also read them from the payload.
         *
         * @param pair whether they are in the columns Lat and Lng instead of Point
         */
        Table.Row withPosition(Table.Row row, GeoPoint position, boolean pair) {
            List<String> cells = new ArrayList<>(row.cells());
            if (pair) {
                Collections.swap(cells, positions.get(PlaceColumn.LAT), positions.get(PlaceColumn.LNG));
            } else {
                cells.set(positions.get(PlaceColumn.POINT), position.toString());
            }
            return new Table.Row(row.number(), row.columns(), cells);
        }

        private static String cell(Table.Row row, int column) {
            return column < row.cells().size() ? row.cells().get(column) : "";
        }
    }

    /** One row read: a place, or why there is none. */
    private record Read(Place place, String reason) {
    }

    public PlaceImporter(AdminDirectory directory, TableReader.Limits limits) {
        this.directory = directory;
        this.limits = limits;
    }

    /**
     * Reads a .xlsx, .csv or .json file. The format is taken from the content, not from the file name.
     *
     * @throws ApiException when the file cannot be used, with a message for the user
     */
    public Result read(InputStream file) throws IOException {
        return read(content(file));
    }

    /** The same, of a file that is in memory. */
    public Result read(byte[] content) {
        return read(TableReaders.forFile(content), content);
    }

    /** Reads a JSON array of objects, numbered from 1. */
    public Result readJson(InputStream file) throws IOException {
        return readJson(content(file));
    }

    /** The same, when it is in memory. */
    public Result readJson(byte[] content) {
        return read(new JsonReader(), content);
    }

    /**
     * Reads the places that were saved, as a JSON array. The limits are those of one request, and the places saved can
     * be many requests together.
     */
    public Result readSaved(byte[] content) {
        return toPlaces(new JsonReader().read(content, TableReader.Limits.NONE), false);
    }

    /** Reads records of a database, numbered from 1. */
    public Result read(List<? extends Map<String, ?>> records) {
        return toPlaces(Table.of(records, limits), false);
    }

    private Result read(TableReader reader, byte[] content) {
        return toPlaces(reader.read(content, limits), reader.strictWidth());
    }

    /** Of a file on the disk, whose size is known before it is read. */
    private static byte[] content(InputStream file) throws IOException {
        FreeMemory.require(file.available());
        return file.readAllBytes();
    }

    /**
     * @param strictWidth whether a value after the last column of the header means that the row is broken
     */
    private Result toPlaces(Table table, boolean strictWidth) {
        // By identity, which is much faster than comparing the column names for every row.
        Map<List<String>, Layout> layouts = new IdentityHashMap<>();
        table.headers().forEach(columns -> layouts.put(columns, Layout.of(columns)));
        requireColumns(table.headers(), layouts);
        List<Table.Row> rows = table.rows();
        // Reading the addresses takes most of the time, and each row is read on its own.
        List<Read> read = IntStream.range(0, rows.size())
                .parallel()
                .mapToObj(i -> {
                    Table.Row row = rows.get(i);
                    if (strictWidth
                            && row.cells().stream().skip(row.columns().size()).anyMatch(cell -> !cell.isEmpty())) {
                        return new Read(null,
                                "The row has more values than there are columns, check for a comma without quotes");
                    }
                    return toPlace(row, layouts.get(row.columns()));
                })
                .toList();
        Result result = new Result(new ArrayList<>(), new ArrayList<>());
        for (int i = 0; i < rows.size(); i++) {
            if (read.get(i).place() != null) {
                result.places().add(read.get(i).place());
            } else {
                result.skipped().add(new Skipped(rows.get(i).number(), read.get(i).reason()));
            }
        }
        if (result.places().isEmpty()) {
            throw new ApiException(ErrorCode.INVALID_DATA, result.skipped().isEmpty()
                    ? "There are no rows"
                    : "No row can be used. Row " + result.skipped().getFirst().row() + ": "
                            + result.skipped().getFirst().reason());
        }
        return result;
    }

    /** Records can differ, so a column is only missing when none of them has it. */
    private static void requireColumns(List<List<String>> headers, Map<List<String>, Layout> layouts) {
        Set<PlaceColumn> known = EnumSet.noneOf(PlaceColumn.class);
        layouts.values().forEach(layout -> known.addAll(layout.positions().keySet()));
        boolean located = known.contains(PlaceColumn.POINT)
                || known.contains(PlaceColumn.LAT) && known.contains(PlaceColumn.LNG);
        if (!known.contains(PlaceColumn.ID) || !known.contains(PlaceColumn.NAME) || !located) {
            String found = headers.stream().flatMap(List::stream).filter(column -> !column.isEmpty()).distinct()
                    .limit(SHOWN_COLUMNS)
                    .collect(Collectors.joining(", "));
            throw new ApiException(ErrorCode.INVALID_DATA, "The columns Id, Name and Point are required (Lat and Lng "
                    + "can be used instead of Point). The columns found are: " + (found.isEmpty() ? "none" : found));
        }
    }

    private Read toPlace(Table.Row row, Layout layout) {
        String id = layout.value(row, PlaceColumn.ID);
        String name = layout.value(row, PlaceColumn.NAME);
        if (id.isEmpty() || name.isEmpty()) {
            return new Read(null, (id.isEmpty() ? "Id" : "Name") + " is empty");
        }
        // Lat and Lng count where Point is empty.
        String point = layout.value(row, PlaceColumn.POINT);
        boolean pair = point.isEmpty() && layout.positions().containsKey(PlaceColumn.LAT);
        String location = pair
                ? withDot(layout.value(row, PlaceColumn.LAT)) + "," + withDot(layout.value(row, PlaceColumn.LNG))
                : location(point);
        GeoPoint position = GeoPoint.parse(location).orElse(null);
        if (position == null) {
            return new Read(null, pair
                    ? "Lat must be a number from -90 to 90 and Lng from -180 to 180"
                    : "Point is not \"lat,lng\" with a latitude from -90 to 90 and a longitude from -180 to 180");
        }
        Address address = directory.read(layout.value(row, PlaceColumn.ADDRESS),
                adminId(layout.value(row, PlaceColumn.CITY_ID)), adminId(layout.value(row, PlaceColumn.DIST_ID)),
                adminId(layout.value(row, PlaceColumn.WARD_ID)));
        Table.Row corrected = GeoPoint.isSwapped(location) ? layout.withPosition(row, position, pair) : row;
        return new Read(new Place(id, name, address, position, layout.payload(corrected)), null);
    }

    /** "lat,lng" of a point, which spreadsheets with a decimal comma can write as "10,5;106,7". */
    private static String location(String point) {
        int semicolon = point.indexOf(';');
        return semicolon < 0
                ? point
                : withDot(point.substring(0, semicolon)) + "," + withDot(point.substring(semicolon + 1));
    }

    private static String withDot(String number) {
        return DECIMAL_COMMA.matcher(number).matches() ? number.replace(',', '.') : number;
    }

    /** Null, so unknown, when it is not a positive whole number. */
    private static Integer adminId(String value) {
        return value.matches("[1-9][0-9]{0,8}") ? Integer.valueOf(value) : null;
    }
}
