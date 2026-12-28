package com.geosearch.common.io;

import com.geosearch.common.exception.ApiException;
import com.geosearch.common.exception.ErrorCode;
import com.geosearch.common.util.Decimals;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.MathContext;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.dhatim.fastexcel.reader.Cell;
import org.dhatim.fastexcel.reader.ReadableWorkbook;
import org.dhatim.fastexcel.reader.ReadingOptions;
import org.dhatim.fastexcel.reader.Row;
import org.dhatim.fastexcel.reader.Sheet;
import org.dhatim.fastexcel.reader.SheetVisibility;
import org.springframework.core.io.InputStreamSource;

/** The rows of the first sheet of a .xlsx file that is not hidden, with each cell as Excel shows it. */
public final class ExcelReader implements TableReader {

    /** Excel shows at most 15 significant digits: 0.1 + 0.2 is 0.3, not 0.30000000000000004. */
    private static final MathContext EXCEL_DIGITS = new MathContext(15);
    /** A number format that shows a date or a time, ignoring quoted text, colours and conditions in brackets. */
    private static final Pattern DATE_FORMAT = Pattern.compile("[dmyhs]", Pattern.CASE_INSENSITIVE);
    private static final Pattern NOT_A_PART_OF_THE_FORMAT = Pattern.compile("\"[^\"]*\"|\\[[^]]*]|\\\\.");
    /** Hours that go on after 24, as [h]:mm shows them. */
    private static final Pattern ELAPSED = Pattern.compile("\\[h+]", Pattern.CASE_INSENSITIVE);
    private static final long SECONDS_PER_DAY = 86_400;
    /** What a formula shows that has failed, such as a lookup that found nothing. */
    private static final Pattern ERROR_VALUE =
            Pattern.compile("#(?:N/A|REF!|VALUE!|NAME\\?|DIV/0!|NUM!|NULL!|SPILL!|CALC!)");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    /** Rows are read one by one, so this only stops files that unpack to far more than there could be places. */
    private static final long MAX_UNPACKED = Runtime.getRuntime().maxMemory();

    /** Opens the file, a second time when it has to be read in another way. */
    private interface Source {
        ReadableWorkbook open(ReadingOptions options) throws IOException;
    }

    @Override
    public Table read(Path file) throws IOException {
        try {
            ExcelLimits.check(file, MAX_UNPACKED);
            // As a file and not as a stream, which the library would keep in memory.
            return readSheet(options -> new ReadableWorkbook(file.toFile(), options));
        } catch (ApiException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            // The library throws various exceptions for broken files and for cells it does not know.
            throw new ApiException(ErrorCode.INVALID_FILE,
                    "The .xlsx file cannot be read. Open it in Excel and save it again", e);
        }
    }

    /** For a file of GeoSearch itself, which needs no check. */
    public static Table readTrusted(InputStreamSource file) throws IOException {
        return readSheet(options -> {
            try (InputStream in = file.getInputStream()) {
                return new ReadableWorkbook(in, options);
            }
        });
    }

    private static Table readSheet(Source file) throws IOException {
        try (ReadableWorkbook workbook = open(file); Stream<Row> stream = sheet(workbook).openStream()) {
            Iterator<Row> sheet = stream.iterator();
            Table.Builder table = new Table.Builder();
            while (sheet.hasNext()) {
                Row row = sheet.next();
                table.add(row.getRowNum(), cells(row));
            }
            return table.build();
        }
    }

    private static Sheet sheet(ReadableWorkbook workbook) {
        return workbook.getSheets()
                .filter(sheet -> sheet.getVisibility() == SheetVisibility.VISIBLE)
                .findFirst()
                .orElseGet(workbook::getFirstSheet);
    }

    private static List<String> cells(Row row) {
        List<String> cells = new ArrayList<>(row.getCellCount());
        for (int i = 0; i < row.getCellCount(); i++) {
            cells.add(row.getOptionalCell(i).map(ExcelReader::text).orElse(""));
        }
        return cells;
    }

    private static ReadableWorkbook open(Source file) throws IOException {
        try {
            return file.open(new ReadingOptions(true, false));
        } catch (RuntimeException e) {
            // Some programs write no styles, which the library needs for number formats. Then there are none.
            return file.open(new ReadingOptions(false, false));
        }
    }

    /** The value as Excel shows it, without its number format: 12.5, 2024-05-01, 07:30, TRUE. An error is no value. */
    private static String text(Cell cell) {
        String raw = cell.getRawValue() == null ? "" : cell.getRawValue().strip();
        return switch (cell.getType()) {
            case NUMBER -> isDate(cell) ? date(cell, raw) : number(raw);
            case FORMULA -> resultOfFormula(cell, raw);
            case BOOLEAN -> text(cell.asBoolean());
            case ERROR -> "";
            case STRING, EMPTY -> cell.getText() == null ? raw : cell.getText().strip();
        };
    }

    private static String resultOfFormula(Cell cell, String raw) {
        if (cell.getValue() instanceof Boolean value) {
            return text(value);
        }
        // Text that a formula or another program wrote, such as the Id "007", is no number.
        if (cell.getValue() instanceof String || !isNumber(raw)) {
            return ERROR_VALUE.matcher(raw).matches() ? "" : raw;
        }
        return isDate(cell) ? date(cell, raw) : number(raw);
    }

    private static String text(Boolean value) {
        return Boolean.TRUE.equals(value) ? "TRUE" : "FALSE";
    }

    private static boolean isDate(Cell cell) {
        String format = cell.getDataFormatString();
        return format != null && DATE_FORMAT.matcher(NOT_A_PART_OF_THE_FORMAT.matcher(format).replaceAll("")).find();
    }

    /** A date, a date with a time, or only a time for a value below one day, as in a column of opening hours. */
    private static String date(Cell cell, String raw) {
        BigDecimal days = new BigDecimal(raw);
        LocalDateTime value;
        try {
            value = cell.asDate();
        } catch (RuntimeException e) {
            // Too large for a date.
            return number(raw);
        }
        // Excel has no negative dates, it shows them as ####.
        if (days.signum() < 0) {
            return number(raw);
        }
        if (days.compareTo(BigDecimal.ONE) < 0) {
            return value.toLocalTime().toString();
        }
        if (ELAPSED.matcher(cell.getDataFormatString()).find()) {
            long minutes = Math.round(days.doubleValue() * SECONDS_PER_DAY / 60);
            return String.format(Locale.ROOT, "%d:%02d", minutes / 60, minutes % 60);
        }
        return value.toLocalTime().equals(LocalTime.MIDNIGHT)
                ? value.toLocalDate().toString()
                : value.format(DATE_TIME);
    }

    private static boolean isNumber(String raw) {
        try {
            new BigDecimal(raw);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private static String number(String raw) {
        return raw.isEmpty() ? "" : Decimals.plain(new BigDecimal(raw).round(EXCEL_DIGITS));
    }
}
