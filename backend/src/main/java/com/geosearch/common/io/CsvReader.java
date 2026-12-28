package com.geosearch.common.io;

import com.geosearch.common.exception.ApiException;
import com.geosearch.common.exception.ErrorCode;
import com.geosearch.common.util.Encodings;
import com.opencsv.CSVReader;
import com.opencsv.CSVReaderBuilder;
import com.opencsv.RFC4180ParserBuilder;
import com.opencsv.exceptions.CsvMalformedLineException;
import com.opencsv.exceptions.CsvValidationException;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.CharacterCodingException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * The rows of a CSV file: UTF-8, or UTF-16 with a byte order mark, separated by commas, semicolons or tabs, with quotes
 * as in RFC 4180.
 */
public final class CsvReader implements TableReader {

    private static final char BYTE_ORDER_MARK = '\uFEFF';
    private static final String SEPARATORS = "\t;,";

    @Override
    public boolean strictWidth() {
        return true;
    }

    @Override
    public Table read(Path file) throws IOException {
        try {
            char separator = separator(file);
            check(file, separator);
            return read(file, separator);
        } catch (CharacterCodingException e) {
            throw new ApiException(
                    ErrorCode.INVALID_FILE, "The CSV file is not UTF-8. In Excel save it as \"CSV UTF-8\"", e);
        } catch (CsvMalformedLineException | CsvValidationException e) {
            throw new ApiException(
                    ErrorCode.INVALID_FILE, "The CSV file is broken, check its quotes", e);
        }
    }

    private static Table read(Path file, char separator) throws IOException, CsvValidationException {
        try (CSVReader reader = new CSVReaderBuilder(text(file))
                .withCSVParser(new RFC4180ParserBuilder().withSeparator(separator).build())
                .build()) {
            Table.Builder table = new Table.Builder();
            int number = 1;
            for (String[] cells = reader.readNext(); cells != null; cells = reader.readNext()) {
                table.add(number++, List.of(cells));
            }
            return table.build();
        }
    }

    /** Where the check below is in a value. */
    private enum Position {
        START, PLAIN, QUOTED, AFTER_QUOTE
    }

    /**
     * Before the rows are read: the reader makes a whole row first and one row can be the whole file. It also takes a
     * value that goes on after its closing quote, together with the rows below up to the next quote.
     */
    private static void check(Path file, char separator) throws IOException {
        Position position = Position.START;
        int row = 1;
        int quotedSince = 0;
        int columns = 1;
        int length = 0;
        int previous = 0;
        try (Reader text = text(file)) {
            for (int c = text.read(); c >= 0; c = text.read()) {
                if (++length > Table.MAX_ROW_LENGTH && position == Position.QUOTED) {
                    throw neverClosed(quotedSince);
                }
                Table.requireLength(length, row);
                if (c == 0) {
                    throw new ApiException(ErrorCode.INVALID_FILE, "The file is not a .xlsx, .csv or .json file");
                } else if (position == Position.QUOTED) {
                    position = c == '"' ? Position.AFTER_QUOTE : Position.QUOTED;
                } else if (c == separator) {
                    Table.requireColumns(++columns);
                    position = Position.START;
                } else if (c == '\n' || c == '\r') {
                    // Both together are one line end.
                    row += c == '\n' && previous == '\r' ? 0 : 1;
                    columns = 1;
                    length = 0;
                    position = Position.START;
                } else if (c == '"' && position != Position.PLAIN) {
                    // Two quotes inside of a value are one that belongs to it.
                    quotedSince = position == Position.START ? row : quotedSince;
                    position = Position.QUOTED;
                } else if (position == Position.AFTER_QUOTE) {
                    throw new ApiException(ErrorCode.INVALID_FILE, "Row " + row + " has text after a closing quote. "
                            + "Write a quote inside of a value twice, and the whole value in quotes");
                } else {
                    position = Position.PLAIN;
                }
                previous = c;
            }
        }
        if (position == Position.QUOTED) {
            throw neverClosed(quotedSince);
        }
    }

    private static ApiException neverClosed(int row) {
        return new ApiException(ErrorCode.INVALID_FILE, "Row " + row + " has a value whose quote is never closed");
    }

    private static Reader text(Path file) throws IOException {
        // Reports wrong bytes, instead of replacing them silently as other readers do.
        BufferedReader text = Files.newBufferedReader(file, Encodings.of(TableReaders.startOf(file, 2)));
        try {
            text.mark(1);
            if (text.read() != BYTE_ORDER_MARK) {
                text.reset();
            }
            return text;
        } catch (IOException e) {
            text.close();
            throw e;
        }
    }

    /** Excel uses a semicolon where the comma is the decimal sign. The header tells which one it is. */
    private static char separator(Path file) throws IOException {
        int[] found = new int[SEPARATORS.length()];
        try (Reader text = text(file)) {
            boolean header = false;
            for (int c = text.read(); c >= 0 && !(header && (c == '\n' || c == '\r')); c = text.read()) {
                header |= !Character.isWhitespace(c);
                int separator = SEPARATORS.indexOf(c);
                if (separator >= 0) {
                    found[separator]++;
                }
            }
        }
        int most = 0;
        for (int i = 1; i < found.length; i++) {
            most = found[i] > found[most] ? i : most;
        }
        return SEPARATORS.charAt(most);
    }
}
