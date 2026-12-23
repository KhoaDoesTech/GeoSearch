package com.geosearch.common.util;

import java.math.BigDecimal;

/** Numbers as text. */
public final class Decimals {

    private static final int MAX_ZEROS = 100;

    private Decimals() {
    }

    /**
     * Without an exponent and without zeros at the end: "4.5" of 4.50, "100" of 1E+2. Only a number with a huge exponent
     * keeps it, because its zeros could fill the memory.
     */
    public static String plain(BigDecimal number) {
        BigDecimal shortest = number.stripTrailingZeros();
        return Math.abs((long) shortest.scale()) > MAX_ZEROS ? shortest.toString() : shortest.toPlainString();
    }
}
