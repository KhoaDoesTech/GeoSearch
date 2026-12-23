package com.geosearch.dataset.config;

import org.springframework.util.unit.DataSize;

/** The rule for GEOSEARCH_MAX_UPLOAD_SIZE, which the server and the command that checks its settings share. */
public final class UploadLimit {

    public static final String VARIABLE = "GEOSEARCH_MAX_UPLOAD_SIZE";
    public static final String RULE = "must be from 1KB to less than 2GB, written with its unit as in 50MB";
    /** A number without a unit is one of bytes, and no file is that small. */
    private static final long MIN_BYTES = 1024;
    /** A file is read into one array. */
    private static final long MAX_BYTES = Integer.MAX_VALUE - 8;

    private UploadLimit() {
    }

    public static boolean allows(DataSize size) {
        return size.toBytes() >= MIN_BYTES && size.toBytes() <= MAX_BYTES;
    }
}
