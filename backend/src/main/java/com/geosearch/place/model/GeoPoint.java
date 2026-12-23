package com.geosearch.place.model;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.lucene.util.SloppyMath;

public record GeoPoint(double lat, double lng) {

    /** Plain decimal numbers only: "10.5,106", not "1e1,106" or "0x1p3,106". Any spaces, also no-break ones. */
    private static final Pattern LAT_LNG = Pattern.compile(
            "[\\s\\h]*([+-]?[0-9]{1,3}(?:\\.[0-9]+)?)[\\s\\h]*,[\\s\\h]*([+-]?[0-9]{1,3}(?:\\.[0-9]+)?)[\\s\\h]*");

    private static final int MAX_LAT = 90;

    /**
     * Reads "lat,lng". A latitude beyond 90 does not exist, so such a text is "lng,lat" and is read like that. In
     * Vietnam this tells the order of every position. Empty when the text is not a valid position.
     */
    public static Optional<GeoPoint> parse(String text) {
        Matcher matcher = LAT_LNG.matcher(text);
        if (!matcher.matches()) {
            return Optional.empty();
        }
        double first = Double.parseDouble(matcher.group(1));
        double second = Double.parseDouble(matcher.group(2));
        return Optional.of(Math.abs(first) > MAX_LAT ? new GeoPoint(second, first) : new GeoPoint(first, second))
                .filter(GeoPoint::isOnEarth);
    }

    /** Whether {@link #parse} reads this text as "lng,lat". */
    public static boolean isSwapped(String text) {
        Matcher matcher = LAT_LNG.matcher(text);
        return matcher.matches() && Math.abs(Double.parseDouble(matcher.group(1))) > MAX_LAT;
    }

    /** The "lat,lng" form that {@link #parse} reads, without an exponent. */
    @Override
    public String toString() {
        return plain(lat) + "," + plain(lng);
    }

    public double distanceKmTo(GeoPoint other) {
        return SloppyMath.haversinMeters(lat, lng, other.lat, other.lng) / 1000;
    }

    private static String plain(double value) {
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }

    private boolean isOnEarth() {
        return Math.abs(lat) <= MAX_LAT && Math.abs(lng) <= 180;
    }
}
