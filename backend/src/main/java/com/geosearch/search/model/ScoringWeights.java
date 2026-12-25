package com.geosearch.search.model;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.stream.DoubleStream;

/**
 * How much each signal counts, and the formula itself. The values are set in application.yml.
 *
 * @param exact added when the query is the whole name of a place
 * @param halfDistanceKm distance at which the distance signal drops to one half
 */
@Schema(description = "How much each signal counts in the score: the weighted average of the signals that apply")
public record ScoringWeights(
        @Schema(description = "Weight of the words found, above 0 and at most 1000", example = "0.4") double text,
        @Schema(description = "Weight of the same word order, 0 to 1000", example = "0.3") double phrase,
        @Schema(description = "Weight of closeness to `focus`, half of it for a `partial` match, 0 to 1000",
                example = "0.5") double distance,
        @Schema(description = "Weight of the wanted city, district or ward, 0 to 1000", example = "0.2") double region,
        @Schema(description = "Added when the query is the whole name, 0 to 1000", example = "0.2") double exact,
        @Schema(description = "Distance at which closeness is one half, above 0 and at most 100000 km", example = "10")
        double halfDistanceKm) {

    private static final double PRECISION = 10_000;
    /** Keeps the sum of the weights far from overflowing, which would turn every score into NaN. */
    public static final double MAX_WEIGHT = 1_000;
    public static final double MAX_HALF_DISTANCE_KM = 100_000;

    /** Rejects values that would make a score negative, infinite or NaN. */
    public ScoringWeights {
        if (!DoubleStream.of(text, phrase, distance, region, exact).allMatch(w -> w >= 0 && w <= MAX_WEIGHT)) {
            throw new IllegalArgumentException("Every weight must be between 0 and 1000");
        }
        if (text == 0) {
            throw new IllegalArgumentException("The text weight must be greater than 0");
        }
        if (!(halfDistanceKm > 0 && halfDistanceKm <= MAX_HALF_DISTANCE_KM)) {
            throw new IllegalArgumentException("The half distance must be greater than 0 and at most 100000");
        }
    }

    /** These weights with some of them replaced, null keeps the current value. */
    public ScoringWeights with(
            Double text, Double phrase, Double distance, Double region, Double exact, Double halfDistanceKm) {
        return new ScoringWeights(
                text == null ? this.text : text,
                phrase == null ? this.phrase : phrase,
                distance == null ? this.distance : distance,
                region == null ? this.region : region,
                exact == null ? this.exact : exact,
                halfDistanceKm == null ? this.halfDistanceKm : halfDistanceKm);
    }

    /**
     * Average of the signals that exist, by weight.
     *
     * @param focused whether a focus was sent. A place whose distance is then unknown counts as far away.
     */
    Score score(Score.MatchType match, double textSignal, double phraseSignal, boolean focused, Double distanceKm,
            Double regionSignal) {
        Double near = !focused ? null : (distanceKm == null ? 0 : 1 / (1 + distanceKm / halfDistanceKm));
        double sum = text * textSignal + phrase * phraseSignal;
        double total = text + phrase;
        if (near != null) {
            // Being near does not make up for words that are missing.
            double weight = match == Score.MatchType.PARTIAL ? distance / 2 : distance;
            sum += weight * near;
            total += weight;
        }
        if (regionSignal != null) {
            sum += region * regionSignal;
            total += region;
        }
        Double exactSignal = match == Score.MatchType.EXACT ? 1.0 : null;
        if (exactSignal != null) {
            sum += exact;
            total += exact;
        }
        return new Score(match, round(sum / total), new Score.Signals(round(textSignal), round(phraseSignal),
                near == null ? null : round(near), regionSignal, exactSignal));
    }

    /** Scores that differ only by floating point noise have to be equal, so that the tie rules apply. */
    private static double round(double value) {
        return Math.round(value * PRECISION) / PRECISION;
    }
}
