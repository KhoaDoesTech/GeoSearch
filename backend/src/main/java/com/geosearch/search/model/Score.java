package com.geosearch.search.model;

import com.fasterxml.jackson.annotation.JsonValue;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Locale;

/**
 * How well one place answers a search. Ordered best first: places with all words in their name come before those that
 * need the address for them, and those before places that miss words. Inside such a group the higher value wins, so
 * that an exact name far away does not jump ahead of a good one nearby.
 */
public record Score(MatchType match, double value, Signals signals) implements Comparable<Score> {

    /** Kinds of match, best first. */
    public enum MatchType {
        /** The query is the whole name, the name without the common prefix, or name and address. */
        EXACT,
        /** Every query word is in the name, or it is a house and its street that was typed. */
        NAME,
        /** Every query word is in the name or the address. */
        FULL,
        /** Words are missing or have typos. */
        PARTIAL;

        @JsonValue
        public String code() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * What a value is made of, each signal between 0 and 1. A null signal is left out of the formula.
     *
     * @param text share of the query words that the place has
     * @param phrase how well the query matches as one phrase
     * @param distance how close the place is to the focus, null without a focus
     * @param region 1 when the place is in the wanted city, district or ward, 0 when not or unknown, null when not
     *         asked
     * @param exact 1 when the query is the whole name, null otherwise, so that it only ever raises the value
     */
    @Schema(description = "Each signal from 0 to 1; a null signal is not part of the score")
    public record Signals(
            @Schema(description = "Share of the query words found") double text,
            @Schema(description = "How well the words match in the same order") double phrase,
            @Schema(nullable = true, description = "Closeness to `focus`. Null without one") Double distance,
            @Schema(nullable = true, description = "1 inside the wanted city, district or ward. Null when none was "
                    + "asked") Double region,
            @Schema(nullable = true, description = "1 when the query is the whole name, otherwise null") Double exact) {
    }

    /** Equal values: the exact name first. */
    @Override
    public int compareTo(Score other) {
        int byGroup = Integer.compare(group(), other.group());
        if (byGroup != 0) {
            return byGroup;
        }
        int byValue = Double.compare(other.value, value);
        return byValue != 0 ? byValue : match.compareTo(other.match);
    }

    /** An exact name and all words in the name are one group. */
    private int group() {
        return match == MatchType.EXACT ? MatchType.NAME.ordinal() : match.ordinal();
    }
}
