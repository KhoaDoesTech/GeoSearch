package com.geosearch.cli.command;

import java.util.Locale;

/** Sizes of files for people, counted as the settings of the server count them. */
final class Sizes {

    private static final double KB = 1024;

    private Sizes() {
    }

    static String text(long bytes) {
        return bytes < KB * KB
                ? String.format(Locale.ROOT, "%.0f KB", Math.ceil(bytes / KB))
                : String.format(Locale.ROOT, "%.1f MB", bytes / KB / KB).replace(".0 ", " ");
    }
}
