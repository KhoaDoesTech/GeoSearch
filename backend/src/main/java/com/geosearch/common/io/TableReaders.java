package com.geosearch.common.io;

import com.geosearch.common.exception.ApiException;
import com.geosearch.common.exception.ErrorCode;
import com.geosearch.common.util.Encodings;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/** Chooses the reader of a file by its content and not by its name. */
public final class TableReaders {

    /** The start of a zip file, which a .xlsx file is. A CSV file can start with "PK" too, as a column name. */
    private static final byte[] ZIP = {'P', 'K', 3, 4};
    /** The old .xls format and files with a password are OLE documents. */
    private static final byte[] OLE = {(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0};
    private static final char BYTE_ORDER_MARK = '\uFEFF';
    /** Enough to find the first character of a file that begins with empty lines. */
    private static final int START_LENGTH = 1_000;

    private TableReaders() {
    }

    /** @throws ApiException when it is empty or a format that is not supported */
    public static TableReader forFile(Path file) throws IOException {
        byte[] start = startOf(file, START_LENGTH);
        if (start.length == 0) {
            throw new ApiException(ErrorCode.INVALID_FILE, "The file is empty");
        }
        if (startsWith(start, OLE)) {
            throw new ApiException(ErrorCode.INVALID_FILE,
                    "Old .xls files and files with a password are not supported. Save it as .xlsx or CSV");
        }
        if (startsWith(start, ZIP)) {
            return new ExcelReader();
        }
        return looksLikeJson(start) ? new JsonReader() : new CsvReader();
    }

    static byte[] startOf(Path file, int length) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            return in.readNBytes(length);
        }
    }

    /** Whether a bracket comes first, which the first column name of a CSV file is not expected to start with. */
    private static boolean looksLikeJson(byte[] content) {
        String start = new String(content, Encodings.of(content))
                .replace(BYTE_ORDER_MARK, ' ').stripLeading();
        return start.startsWith("[") || start.startsWith("{");
    }

    private static boolean startsWith(byte[] content, byte[] start) {
        return content.length >= start.length && Arrays.equals(content, 0, start.length, start, 0, start.length);
    }
}
