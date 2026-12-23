package com.geosearch.common.io;

import com.geosearch.common.exception.ApiException;
import com.geosearch.common.exception.ErrorCode;
import java.util.Arrays;

/** Chooses the reader of a file by its content and not by its name. */
public final class TableReaders {

    /** The start of a zip file, which a .xlsx file is. A CSV file can start with "PK" too, as a column name. */
    private static final byte[] ZIP = {'P', 'K', 3, 4};
    /** The old .xls format and files with a password are OLE documents. */
    private static final byte[] OLE = {(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0};
    private static final byte[] UTF8_MARK = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};

    private TableReaders() {
    }

    /** @throws ApiException when it is empty or a format that is not supported */
    public static TableReader forFile(byte[] content) {
        if (content.length == 0) {
            throw new ApiException(ErrorCode.INVALID_FILE, "The file is empty");
        }
        if (startsWith(content, OLE)) {
            throw new ApiException(ErrorCode.INVALID_FILE,
                    "Old .xls files and files with a password are not supported. Save it as .xlsx or CSV");
        }
        if (startsWith(content, ZIP)) {
            return new ExcelReader();
        }
        return looksLikeJson(content) ? new JsonReader() : new CsvReader();
    }

    /** Whether a bracket comes first, which the first column name of a CSV file is not expected to start with. */
    private static boolean looksLikeJson(byte[] content) {
        int start = startsWith(content, UTF8_MARK) ? UTF8_MARK.length : 0;
        while (start < content.length && " \t\r\n".indexOf(content[start]) >= 0) {
            start++;
        }
        return start < content.length && (content[start] == '[' || content[start] == '{');
    }

    private static boolean startsWith(byte[] content, byte[] start) {
        return content.length >= start.length && Arrays.equals(content, 0, start.length, start, 0, start.length);
    }
}
