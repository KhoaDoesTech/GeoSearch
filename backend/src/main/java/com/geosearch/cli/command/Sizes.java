package com.geosearch.cli.command;

import java.util.Locale;

/** Sizes of files for people, counted as the settings of the server count them. */
final class Sizes {

    private static final double KB = 1024;

    private Sizes() {
    }

    static String text(long bytes) {
        if (bytes < KB * KB) {
            return String.format(Locale.ROOT, "%.0f KB", Math.ceil(bytes / KB));
        }
        double size = bytes / KB / KB;
        return String.format(Locale.ROOT, size < KB ? "%.1f MB" : "%.1f GB", size < KB ? size : size / KB)
                .replace(".0 ", " ");
    }
}
