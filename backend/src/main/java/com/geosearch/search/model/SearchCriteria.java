package com.geosearch.search.model;

import com.geosearch.common.util.TextNormalizer;
import com.geosearch.common.util.TextNormalizer.AccentedWord;
import com.geosearch.geography.model.AdminAreas;
import com.geosearch.place.model.GeoPoint;
import java.util.Arrays;
import java.util.List;

/**
 * What places are scored against. The same for every source, so that their scores can be compared.
 *
 * @param words of the query
 * @param accented the words of the query that were typed with accents, which prefer places that have them
 * @param focus location of the user, null when unknown
 * @param wanted the city, district or ward the search is limited to
 */
public record SearchCriteria(
        List<String> words, List<AccentedWord> accented, GeoPoint focus, AdminAreas wanted, ScoringWeights weights) {

    /** How much the phrase signal keeps when a place has other accents than those typed. */
    private static final double OTHER_ACCENTS = 0.8;

    /** The criteria of a query as it was typed. */
    public static SearchCriteria of(String text, GeoPoint focus, AdminAreas wanted, ScoringWeights weights) {
        List<AccentedWord> typed = TextNormalizer.accentedWords(text);
        return new SearchCriteria(TextNormalizer.searchWords(text),
                typed.stream().anyMatch(AccentedWord::hasAccents) ? typed : List.of(), focus, wanted, weights);
    }

    /**
     * @param starts where the name of the place can also start, see {@link NamePrefixes#startsOf}
     * @param wordWeights how much each query word counts, rare words count more
     * @param distanceKm from the focus, null when unknown
     */
    public Score score(PlaceText place, int starts, double[] wordWeights, Double distanceKm, AdminAreas areas) {
        List<String> spelled = place.spelled(words);
        return weights.score(place.match(spelled, starts), place.coverage(words, wordWeights),
                place.phrase(spelled, starts), focus != null, distanceKm, region(areas));
    }

    /**
     * The score of a place that has the words but with other accents than the typed ones, while other places have the
     * typed ones: its name is not exactly what was typed.
     */
    public Score withOtherAccents(Score score, Double distanceKm) {
        Score.Signals signals = score.signals();
        Score.MatchType match = score.match() == Score.MatchType.EXACT ? Score.MatchType.NAME : score.match();
        return weights.score(match, signals.text(), signals.phrase() * OTHER_ACCENTS, focus != null, distanceKm,
                signals.region());
    }

    /** Null when no area was asked for. A place whose area is unknown counts as outside, like an unknown distance. */
    private Double region(AdminAreas areas) {
        if (wanted.equals(AdminAreas.UNKNOWN)) {
            return null;
        }
        Double agreement = areas.agreementWith(wanted);
        return agreement == null ? 0 : agreement;
    }

    /** Whether a place with these units is known to be outside of what is wanted. */
    public boolean excludes(AdminAreas areas) {
        if (wanted.equals(AdminAreas.UNKNOWN)) {
            return false;
        }
        Double agreement = areas.agreementWith(wanted);
        return agreement != null && agreement == 0;
    }

    /** Every word counts the same, for when nothing is known about how rare the words are. */
    public double[] equalWordWeights() {
        double[] equal = new double[words.size()];
        Arrays.fill(equal, 1);
        return equal;
    }
}
