package com.geosearch.common.util;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

/** How the text of a file is encoded. */
public final class Encodings {

    private Encodings() {
    }

    /** UTF-16 when the file starts with its byte order mark, as some programs of Windows write it, otherwise UTF-8. */
    public static Charset of(byte[] content) {
        boolean utf16 = content.length >= 2
                && ((content[0] == (byte) 0xFF && content[1] == (byte) 0xFE)
                        || (content[0] == (byte) 0xFE && content[1] == (byte) 0xFF));
        // This decoder reads the byte order mark and picks the byte order from it.
        return utf16 ? StandardCharsets.UTF_16 : StandardCharsets.UTF_8;
    }
}
