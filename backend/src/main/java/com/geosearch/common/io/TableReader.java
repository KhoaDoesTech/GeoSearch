package com.geosearch.common.io;

import com.geosearch.common.exception.ApiException;
import com.geosearch.common.exception.ErrorCode;

/**
 * Reads one format of tabular data. A new format is added by implementing this interface and choosing it in
 * {@link TableReaders#forFile}.
 */
public interface TableReader {

    /**
     * How much is read at most, so that a broken or huge file cannot use up the memory.
     *
     * @param rows without the header
     * @param columns of one row
     */
    record Limits(int rows, int columns) {

        public static final Limits NONE = new Limits(Integer.MAX_VALUE, Integer.MAX_VALUE);

        /**
         * @param rowsRead so far, without the header
         * @throws ApiException when a limit is exceeded
         */
        void check(int rowsRead, int columnCount) {
            if (rowsRead > rows) {
                throw new ApiException(ErrorCode.INVALID_DATA, "There are more than " + rows + " rows");
            }
            if (columnCount > columns) {
                throw new ApiException(ErrorCode.INVALID_DATA, "A row has more than " + columns + " columns");
            }
        }
    }

    /** @throws ApiException when the content cannot be read or exceeds the limits */
    Table read(byte[] content, Limits limits);

    /**
     * Whether a value after the last column means that the row is broken, which in CSV is what a comma without quotes
     * does. In Excel such a cell is only a note.
     */
    default boolean strictWidth() {
        return false;
    }
}
