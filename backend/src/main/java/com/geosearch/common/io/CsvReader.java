package com.geosearch.common.io;

import com.geosearch.common.exception.ApiException;
import com.geosearch.common.exception.ErrorCode;
import com.opencsv.CSVReader;
import com.opencsv.CSVReaderBuilder;
import com.opencsv.RFC4180ParserBuilder;
import com.opencsv.exceptions.CsvValidationException;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * The rows of a CSV file: UTF-8, or UTF-16 with a byte order mark, separated by commas, semicolons or tabs, with quotes
 * as in RFC 4180. The file is decoded while it is read, because its whole text would take several times its size.
 */
public final class CsvReader implements TableReader {

    private static final char BYTE_ORDER_MARK = '\uFEFF';
    private static final String SEPARATORS = "\t;,";

    @Override
    public boolean strictWidth() {
        return true;
    }

    @Override
    public Table read(byte[] content, Limits limits) {
        try {
            char separator = separator(content);
            check(content, separator, limits);
            return read(content, separator, limits);
        } catch (CharacterCodingException e) {
            throw new ApiException(
                    ErrorCode.INVALID_FILE, "The CSV file is not UTF-8. In Excel save it as \"CSV UTF-8\"", e);
        } catch (IOException | CsvValidationException e) {
            throw new ApiException(
                    ErrorCode.INVALID_FILE, "The CSV file is broken, check that every quote is closed", e);
        }
    }

    private static Table read(byte[] content, char separator, Limits limits)
            throws IOException, CsvValidationException {
        try (CSVReader reader = new CSVReaderBuilder(text(content))
                .withCSVParser(new RFC4180ParserBuilder().withSeparator(separator).build())
                .build()) {
            Table.Builder table = new Table.Builder(limits);
            int number = 1;
            for (String[] cells = reader.readNext(); cells != null; cells = reader.readNext()) {
                table.add(number++, List.of(cells));
            }
            return table.build();
        }
    }

    /** Before the rows are read, because the reader makes a whole row first and one row can be the whole file. */
    private static void check(byte[] content, char separator, Limits limits) throws IOException {
        Reader text = text(content);
        boolean quoted = false;
        int columns = 1;
        for (int c = text.read(); c >= 0; c = text.read()) {
            if (c == 0) {
                throw new ApiException(ErrorCode.INVALID_FILE, "The file is not a .xlsx, .csv or .json file");
            } else if (c == '"') {
                quoted = !quoted;
            } else if (!quoted && c == separator) {
                limits.check(0, ++columns);
            } else if (!quoted && c == '\n') {
                columns = 1;
            }
        }
    }

    private static Reader text(byte[] content) throws IOException {
        // The UTF_16 decoder reads the byte order mark and picks the byte order from it.
        boolean utf16 = content.length >= 2
                && ((content[0] == (byte) 0xFF && content[1] == (byte) 0xFE)
                        || (content[0] == (byte) 0xFE && content[1] == (byte) 0xFF));
        Charset charset = utf16 ? StandardCharsets.UTF_16 : StandardCharsets.UTF_8;
        // A decoder reports wrong bytes. With the charset alone they would be replaced silently.
        Reader text = new BufferedReader(
                new InputStreamReader(new ByteArrayInputStream(content), charset.newDecoder()));
        text.mark(1);
        if (text.read() != BYTE_ORDER_MARK) {
            text.reset();
        }
        return text;
    }

    /** Excel uses a semicolon where the comma is the decimal sign. The header tells which one it is. */
    private static char separator(byte[] content) throws IOException {
        Reader text = text(content);
        int[] found = new int[SEPARATORS.length()];
        boolean header = false;
        for (int c = text.read(); c >= 0 && !(header && (c == '\n' || c == '\r')); c = text.read()) {
            header |= !Character.isWhitespace(c);
            int separator = SEPARATORS.indexOf(c);
            if (separator >= 0) {
                found[separator]++;
            }
        }
        int most = 0;
        for (int i = 1; i < found.length; i++) {
            most = found[i] > found[most] ? i : most;
        }
        return SEPARATORS.charAt(most);
    }
}
