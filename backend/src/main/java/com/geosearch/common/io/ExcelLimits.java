package com.geosearch.common.io;

import com.fasterxml.aalto.stax.InputFactoryImpl;
import com.geosearch.common.exception.ApiException;
import com.geosearch.common.exception.ErrorCode;
import com.geosearch.common.util.FreeMemory;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Set;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Refuses .xlsx files that would need far more memory than their size tells, before they are read: a few kilobytes can
 * unpack to gigabytes, and one cell in a column that does not exist makes a row of millions of cells. The parts are
 * passed through once without keeping them.
 */
final class ExcelLimits {

    /** The last column is XFD. */
    private static final int MAX_COLUMNS = 16_384;
    private static final int MAX_COLUMN_LETTERS = 3;
    /** Of one row, of a text that cells share, or between two tags. */
    private static final int MAX_TEXT = Table.MAX_ROW_LENGTH;
    /** What the reader of the workbook keeps as a whole: texts that cells share, and formats. It passes over the rest. */
    private static final Set<String> KEPT = Set.of("si", "numFmt", "xf");
    /** Of a short text in memory, for each byte of its XML. */
    private static final int BYTES_PER_KEPT_BYTE = 4;
    private static final String CDATA = "<![CDATA[";
    private static final XMLInputFactory XML = xml();
    private static final Logger log = LoggerFactory.getLogger(ExcelLimits.class);

    private ExcelLimits() {
    }

    /**
     * @param maxUnpacked bytes of all parts together
     * @throws ApiException when a limit is exceeded
     */
    static void check(Path file, long maxUnpacked) throws IOException {
        // The libraries that the reader of the workbook uses, so that both see the same parts and mistakes.
        try (ZipFile zip = ZipFile.builder().setPath(file).get()) {
            long left = maxUnpacked;
            long kept = 0;
            for (ZipArchiveEntry entry : Collections.list(zip.getEntries())) {
                try (Unpacked part = new Unpacked(zip.getInputStream(entry), left)) {
                    try {
                        kept += checkCells(part) ? part.count : 0;
                    } catch (XMLStreamException e) {
                        // A picture or a broken part, which the reader of the workbook does not read any further either.
                        log.debug("{} is not XML", entry.getName());
                    }
                    left -= part.count;
                }
            }
            FreeMemory.require(kept * BYTES_PER_KEPT_BYTE);
        }
    }

    /** @return whether the part is kept in memory as a whole */
    private static boolean checkCells(InputStream part) throws XMLStreamException {
        XMLStreamReader reader = XML.createXMLStreamReader(part);
        int cells = 0;
        long text = 0;
        boolean kept = false;
        while (reader.hasNext()) {
            switch (reader.next()) {
                case XMLStreamConstants.START_ELEMENT -> {
                    kept |= KEPT.contains(reader.getLocalName());
                    switch (reader.getLocalName()) {
                        case "row" -> {
                            cells = 0;
                            text = 0;
                        }
                        case "c" -> {
                            cells++;
                            if (cells > MAX_COLUMNS || columnLetters(reader.getAttributeValue(null, "r"))
                                    > MAX_COLUMN_LETTERS) {
                                throw tooLarge("a row has more columns than Excel allows");
                            }
                        }
                        // A text that cells share.
                        case "si" -> text = 0;
                        default -> { }
                    }
                }
                case XMLStreamConstants.CHARACTERS, XMLStreamConstants.CDATA, XMLStreamConstants.SPACE -> {
                    text += reader.getTextLength();
                    if (text > MAX_TEXT) {
                        throw tooLarge("a row is too long");
                    }
                }
                default -> { }
            }
        }
        return kept;
    }

    /** Of a cell like "AB12". */
    private static int columnLetters(String cell) {
        int letters = 0;
        while (cell != null && letters < cell.length() && Character.isLetter(cell.charAt(letters))) {
            letters++;
        }
        return letters;
    }

    private static ApiException tooLarge(String reason) {
        return new ApiException(ErrorCode.INVALID_FILE, "The .xlsx file cannot be read, " + reason);
    }

    private static XMLInputFactory xml() {
        XMLInputFactory factory = new InputFactoryImpl();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        return factory;
    }

    /** A part of the file, counted while it is unpacked. */
    private static final class Unpacked extends FilterInputStream {

        private final long max;
        private long count;
        /** Bytes since the last tag, which bounds what the parser itself keeps: a name, an attribute, a text. */
        private int sinceTag;
        /** How many characters of the start of a CDATA section, in which "<" is text, were just read. */
        private int started;
        /** How many brackets of its end. */
        private int brackets;

        Unpacked(InputStream part, long max) {
            super(part);
            this.max = max;
        }

        @Override
        public int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) < 0 ? -1 : one[0] & 0xFF;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            int read = super.read(buffer, offset, length);
            count += Math.max(0, read);
            if (count > max) {
                throw tooLarge("it unpacks to more data than fits in the memory of the server");
            }
            for (int i = offset; i < offset + read; i++) {
                sinceTag++;
                // UTF-16 has a zero beside each of these characters.
                if (buffer[i] != 0) {
                    follow((char) buffer[i]);
                }
                if (sinceTag > MAX_TEXT) {
                    throw tooLarge("a cell is too long");
                }
            }
            return read;
        }

        private void follow(char c) {
            if (started == CDATA.length()) {
                if (c == '>' && brackets >= 2) {
                    started = 0;
                }
                brackets = c == ']' ? brackets + 1 : 0;
            } else if (c == CDATA.charAt(started)) {
                started++;
            } else {
                started = c == '<' ? 1 : 0;
            }
            if (c == '<' && started == 1) {
                sinceTag = 0;
            }
        }
    }
}
