package com.geosearch.common.io;

import com.geosearch.common.exception.ApiException;
import com.geosearch.common.exception.ErrorCode;
import com.geosearch.common.util.Decimals;
import com.geosearch.common.util.FreeMemory;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Rows of cells with the names of their columns.
 *
 * @param headers every set of columns that rows have: one of a file, and one for each kind of record in JSON or a
 *         database, where records can differ
 */
public record Table(List<List<String>> headers, List<Row> rows) {

    /** As many as Excel has. A row with more is a file without line ends, which must not be read as one row. */
    private static final int MAX_COLUMNS = 16_384;

    /** Characters of one row, which is in memory as a whole. Longer is a file without line ends or quotes. */
    static final int MAX_ROW_LENGTH = 8 << 20;

    /**
     * @param number as a spreadsheet shows it, or the position of a record counted from 1
     * @param columns one of the headers, the same object, so that rows only take the memory of their values
     * @param cells in the order of the columns, of a file sometimes fewer or more
     */
    public record Row(int number, List<String> columns, List<String> cells) {
    }

    /**
     * The table of records, as of JSON or of a database query. A value is text, a number, a boolean or null.
     *
     * @throws ApiException when a value is something else or the memory is not enough
     */
    public static Table of(List<? extends Map<String, ?>> records) {
        Builder table = new Builder();
        records.forEach(table::add);
        return table.build();
    }

    /** Takes the rows while they are read, and refuses more of them than the memory allows. */
    static final class Builder {

        // What a row takes besides the characters of its values, and then the place that is made of it.
        private static final long BYTES_PER_ROW = 80;
        private static final long BYTES_PER_VALUE = 50;
        private static final long BYTES_PER_PLACE = 350;

        private final Map<List<String>, List<String>> headers = new LinkedHashMap<>();
        private final List<Row> rows = new ArrayList<>();
        /** Of a file, once its first row with a value was read. */
        private List<String> columns;
        private int records;
        /** Of the rows since the free memory was last looked at. */
        private long added;

        /**
         * Takes a row of a file, of which the first one is the header. Passes over empty rows and the empty cells at the
         * end of a row: spreadsheets can have a million of them around the data, with nothing but a format.
         */
        void add(int number, List<String> cells) {
            List<String> values = cells.stream().map(Table::trimmed).toList();
            int filled = values.size();
            while (filled > 0 && values.get(filled - 1).isEmpty()) {
                filled--;
            }
            if (filled == 0) {
                return;
            }
            values = List.copyOf(values.subList(0, filled));
            if (columns == null) {
                columns = header(values);
            } else {
                add(number, columns, values);
            }
        }

        void add(Map<String, ?> record) {
            records++;
            List<String> values = new ArrayList<>(record.size());
            record.forEach((column, value) -> values.add(trimmed(text(column, value))));
            add(records, header(record.keySet().stream().map(Table::trimmed).toList()), values);
        }

        private List<String> header(List<String> columns) {
            requireColumns(columns.size());
            return headers.computeIfAbsent(columns, header -> header);
        }

        private void add(int number, List<String> columns, List<String> values) {
            requireColumns(values.size());
            rows.add(new Row(number, columns, values));
            added += BYTES_PER_ROW + values.stream()
                    .mapToLong(value -> value.isEmpty() ? Integer.BYTES : BYTES_PER_VALUE + 2L * value.length()).sum();
            if (added > FreeMemory.RESERVE / 2) {
                FreeMemory.require(rows.size() * BYTES_PER_PLACE);
                added = 0;
            }
        }

        Table build() {
            FreeMemory.require(rows.size() * BYTES_PER_PLACE);
            return new Table(List.copyOf(headers.values()), rows);
        }
    }

    static void requireColumns(int count) {
        if (count > MAX_COLUMNS) {
            throw new ApiException(ErrorCode.INVALID_DATA, "A row has more than " + MAX_COLUMNS + " columns");
        }
    }

    static void requireLength(long characters, int row) {
        if (characters > MAX_ROW_LENGTH) {
            throw new ApiException(ErrorCode.INVALID_DATA, "Row " + row + " is longer than " + MAX_ROW_LENGTH
                    + " characters");
        }
    }

    /** Without the spaces around it, also those that text copied from web pages has: no-break and invisible ones. */
    private static String trimmed(String text) {
        int start = 0;
        int end = text.length();
        while (start < end && isBlank(text.charAt(start))) {
            start++;
        }
        while (start < end && isBlank(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(start, end);
    }

    private static boolean isBlank(char c) {
        return Character.isWhitespace(c) || Character.isSpaceChar(c) || Character.getType(c) == Character.FORMAT;
    }

    private static String text(String column, Object value) {
        return switch (value) {
            case null -> "";
            case String text -> text;
            case BigDecimal number -> Decimals.plain(number);
            // NaN and infinity, which a database column can hold, are no values.
            case Double number when !Double.isFinite(number) -> "";
            case Float number when !Float.isFinite(number) -> "";
            case Double number -> Decimals.plain(BigDecimal.valueOf(number));
            case Float number -> Decimals.plain(new BigDecimal(number.toString()));
            case Number number -> number.toString();
            case Boolean bool -> bool.toString();
            default -> throw notAValue(column);
        };
    }

    static ApiException notAValue(String column) {
        return new ApiException(
                ErrorCode.INVALID_DATA, "The value of " + column + " must be text, a number or a boolean");
    }
}
