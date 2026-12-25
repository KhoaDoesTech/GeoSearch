package com.geosearch.search.service;

import static com.geosearch.common.exception.ApiException.invalidParameter;

import com.geosearch.place.model.GeoPoint;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Reads the text of one query parameter. A blank value counts as not sent and reads as null, a wrong one is a 400 with
 * a message that names the parameter.
 */
final class RequestValues {

    private static final Pattern DIGITS = Pattern.compile("[0-9]{1,10}");
    private static final Pattern DECIMAL = Pattern.compile("[0-9]{1,10}(\\.[0-9]{1,20})?");

    private RequestValues() {
    }

    static String text(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    static Integer positiveInteger(String name, String value) {
        return positiveInteger(name, value, Integer.MAX_VALUE);
    }

    static Integer positiveInteger(String name, String value, int max) {
        String text = text(value);
        if (text == null) {
            return null;
        }
        // Only the digits 0 to 9, which Long.parseLong would not insist on.
        long number = DIGITS.matcher(text).matches() ? Long.parseLong(text) : 0;
        if (number < 1 || number > max) {
            throw invalidParameter(name, name + (max == Integer.MAX_VALUE
                    ? " must be a whole number greater than 0"
                    : " must be a whole number from 1 to " + max));
        }
        return (int) number;
    }

    /** @param aboveZero whether 0 itself is refused */
    static Double number(String name, String value, boolean aboveZero, double max) {
        String text = text(value);
        if (text == null) {
            return null;
        }
        // Not Double.valueOf alone, which also takes "0x1p3", "1d" and "NaN".
        double number = DECIMAL.matcher(text).matches() ? Double.parseDouble(text) : -1;
        if (number < 0 || number > max || (aboveZero && number == 0)) {
            throw invalidParameter(name, String.format(Locale.ROOT, "%s must be a number %s %.0f", name,
                    aboveZero ? "above 0 and at most" : "from 0 to", max));
        }
        return number;
    }

    static GeoPoint point(String name, String value) {
        String text = text(value);
        if (text == null) {
            return null;
        }
        return GeoPoint.parse(text)
                .orElseThrow(() -> invalidParameter(name, name + " must be \"lat,lng\", for example 10.03,105.77"));
    }

    /** One of the allowed values, in upper or lower case. Returns it as it is written in the list. */
    static String oneOf(String name, String value, List<String> allowed) {
        String text = text(value);
        if (text == null) {
            return null;
        }
        return allowed.stream().filter(text::equalsIgnoreCase).findFirst()
                .orElseThrow(() -> invalidParameter(name, name + " must be one of " + String.join(", ", allowed)));
    }

    static <E extends Enum<E>> E choice(String name, String value, Class<E> type) {
        String text = text(value);
        if (text == null) {
            return null;
        }
        return constant(type, text).orElseThrow(() -> invalidParameter(name, name + " must be " + Arrays
                .stream(type.getEnumConstants())
                .map(constant -> constant.name().toLowerCase(Locale.ROOT))
                .collect(Collectors.joining(" or "))));
    }

    static <E extends Enum<E>> Optional<E> constant(Class<E> type, String text) {
        return Arrays.stream(type.getEnumConstants())
                .filter(constant -> constant.name().equalsIgnoreCase(text.strip()))
                .findFirst();
    }
}
