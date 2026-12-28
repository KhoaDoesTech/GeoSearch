package com.geosearch.common.io;

import com.geosearch.common.exception.ApiException;
import java.io.IOException;
import java.nio.file.Path;

/**
 * Reads one format of tabular data. A new format is added by implementing this interface and choosing it in
 * {@link TableReaders#forFile}.
 */
public interface TableReader {

    /**
     * Reads from the disk row by row, so that a file can be larger than the memory that is left.
     *
     * @throws ApiException when the content cannot be read or its rows do not fit into the memory
     */
    Table read(Path file) throws IOException;

    /**
     * Whether a value after the last column means that the row is broken, which in CSV is what a comma without quotes
     * does. In Excel such a cell is only a note.
     */
    default boolean strictWidth() {
        return false;
    }
}
