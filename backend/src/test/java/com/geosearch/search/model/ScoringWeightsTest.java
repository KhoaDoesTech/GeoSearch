package com.geosearch.search.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ScoringWeightsTest {

    private final ScoringWeights weights = new ScoringWeights(0.5, 0.3, 0.2, 0.25, 0.2, 10);

    @Test
    void combinesTheSignalsByWeight() {
        assertThat(score(1, 1, true, 0.0).value()).isEqualTo(1);
        Score score = score(0.5, 1, true, 30.0);
        assertThat(score.value()).isCloseTo(0.25 + 0.3 + 0.2 * 0.25, within(1e-4));
        assertThat(score.signals()).isEqualTo(new Score.Signals(0.5, 1, 0.25, null, null));
    }

    @Test
    void withoutAFocusTheDistanceWeightIsLeftOut() {
        assertThat(score(1, 1, false, null).value()).isEqualTo(1);
        assertThat(score(1, 0, false, null).value()).isCloseTo(0.5 / 0.8, within(1e-4));
        assertThat(score(1, 0, false, 3.0).signals().distance()).isNull();
    }

    @Test
    void anUnknownDistanceCountsAsFarWhenThereIsAFocus() {
        assertThat(score(1, 1, true, null).value()).isEqualTo(0.8);
        assertThat(score(1, 1, true, null).signals().distance()).isZero();
    }

    @Test
    void fartherIsAlwaysLower() {
        assertThat(score(1, 1, true, 1500.0).value()).isLessThan(score(1, 1, true, 1000.0).value());
    }

    @Test
    void scoresThatDifferOnlyByRoundingAreEqual() {
        assertThat(score(0.1 + 0.2, 0, false, null)).isEqualTo(score(0.3, 0, false, null));
    }

    private Score score(double text, double phrase, boolean focused, Double distanceKm) {
        return weights.score(Score.MatchType.NAME, text, phrase, focused, distanceKm, null);
    }

    @Test
    void theRegionCountsOnlyWhenKnown() {
        assertThat(weights.score(Score.MatchType.NAME, 1, 0, false, null, 1.0).value()).isCloseTo(0.75 / 1.05, within(1e-4));
        assertThat(weights.score(Score.MatchType.NAME, 1, 0, false, null, 0.0).value()).isCloseTo(0.5 / 1.05, within(1e-4));
        assertThat(weights.score(Score.MatchType.NAME, 1, 0, false, null, null).value()).isCloseTo(0.5 / 0.8, within(1e-4));
    }

    @Test
    void beingNearDoesNotMakeUpForMissingWords() {
        ScoringWeights nearFirst = new ScoringWeights(0.4, 0.3, 0.5, 0.2, 0.2, 10);
        Score near = nearFirst.score(Score.MatchType.PARTIAL, 0.5, 0.5, true, 0.5, null);
        Score far = nearFirst.score(Score.MatchType.PARTIAL, 0.9, 0.9, true, 600.0, null);

        assertThat(far).isLessThan(near);
        assertThat(nearFirst.score(Score.MatchType.PARTIAL, 0.5, 0.5, true, 5.0, null))
                .as("the nearer one of two that miss as much").isGreaterThan(near);
    }

    @Test
    void theKindOfMatchGoesBeforeTheValue() {
        Score exact = weights.score(Score.MatchType.EXACT, 0.1, 0, false, null, null);
        Score partial = weights.score(Score.MatchType.PARTIAL, 1, 1, false, null, null);
        Score better = weights.score(Score.MatchType.PARTIAL, 1, 1, true, 0.0, null);
        Score worse = weights.score(Score.MatchType.PARTIAL, 0.5, 1, false, null, null);

        assertThat(exact).isLessThan(partial);
        assertThat(better).isLessThan(worse);
        assertThat(better).isEqualByComparingTo(partial);
    }

    @Test
    void anExactNameRaisesTheValueButDoesNotJumpAheadOfABetterOne() {
        Score exact = weights.score(Score.MatchType.EXACT, 1, 0, false, null, null);
        Score named = weights.score(Score.MatchType.NAME, 1, 1, false, null, null);
        Score nameOnly = weights.score(Score.MatchType.NAME, 1, 0, false, null, null);

        assertThat(exact.value()).isGreaterThan(nameOnly.value());
        assertThat(exact.signals().exact()).isEqualTo(1);
        assertThat(named).as("higher value first").isLessThan(exact);
        assertThat(weights.score(Score.MatchType.EXACT, 1, 1, false, null, null)).as("exact first on a tie")
                .isLessThan(named);
    }

    @Test
    void replacesOnlyTheGivenWeights() {
        assertThat(weights.with(null, null, null, null, null, null)).isEqualTo(weights);
        assertThat(weights.with(1.0, null, 0.0, null, null, 5.0))
                .isEqualTo(new ScoringWeights(1, 0.3, 0, 0.25, 0.2, 5));
    }

    @ParameterizedTest
    @CsvSource({
            "-0.1, 0.3, 0.2, 0.2, 10, must be between 0 and 1000",
            "0.4, Infinity, 0.2, 0.2, 10, must be between 0 and 1000",
            "0.4, 0.3, NaN, 0.2, 10, must be between 0 and 1000",
            "0.4, 0.3, 0.2, -1, 10, must be between 0 and 1000",
            "1e308, 1e308, 0.2, 0.2, 10, must be between 0 and 1000",
            "0, 0.3, 0.2, 0.2, 10, text weight must be greater than 0",
            "0.4, 0.3, 0.2, 0.2, 0, half distance",
            "0.4, 0.3, 0.2, 0.2, Infinity, half distance",
    })
    void rejectsWeightsThatWouldBreakTheScore(
            double text, double phrase, double distance, double region, double halfDistance, String message) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new ScoringWeights(text, phrase, distance, region, 0.2, halfDistance))
                .withMessageContaining(message);
    }
}
