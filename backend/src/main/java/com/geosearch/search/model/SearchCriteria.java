package com.geosearch.search.model;

import com.geosearch.common.util.TextNormalizer;
import com.geosearch.common.util.TextNormalizer.AccentedWord;
import com.geosearch.common.util.TextNormalizer.NumberedUnit;
import com.geosearch.geography.model.AdminAreas;
import com.geosearch.geography.model.Agreement;
import com.geosearch.place.model.GeoPoint;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * What places are scored against. The same for every source, so that their scores can be compared.
 *
 * @param words of the query
 * @param joined neighbouring words that a place can have as one
 * @param accented the words of the query that were typed with accents, which prefer places that have them
 * @param units the numbered units among the words, such as "quận 5", which a place needs as they are
 * @param street the word for a street among the words, which many addresses leave out, empty without one
 * @param focus location of the user, null when unknown
 * @param wanted the city, district or ward the search is limited to
 */
public record SearchCriteria(
        List<String> words, List<JoinedWords> joined, List<AccentedWord> accented, List<NumberedUnit> units,
        String street, GeoPoint focus, AdminAreas wanted, ScoringWeights weights) {

    /** How much the phrase signal keeps when a place has other accents, or leaves out a word that says what it is. */
    private static final double NOT_AS_TYPED = 0.8;

    public static final AccentedWord STREET = AccentedWord.of("đường");

    /** The first one that was typed counts: "Phố Núi đường Lê Lợi". */
    private static final List<AccentedWord> STREETS =
            List.of(STREET, AccentedWord.of("duong"), AccentedWord.of("phố"));

    /** Without accents it mostly is "phở", but not behind the number of a house: "8 pho hang bac". */
    private static final AccentedWord PHO = AccentedWord.of("pho");

    /** "Số 13 Nguyễn Du" is "13 Nguyễn Du", as most addresses have it, but "số 5" alone can be "Đường số 5". */
    private static final Pattern BEFORE_HOUSE_NUMBER = Pattern.compile("(?iu)^s[ốo]( nh[àa])? (?=\\d\\S* \\p{L})");

    /** VietMap has streets and houses as "Đường Trần Phú" and "12 Đường Trần Phú". */
    private static final Pattern BEFORE_STREET = Pattern.compile("(?iu)^(\\S*\\d\\S* )?(đường|phố) ");

    /** The words of a query and how much each counts. */
    private record Query(List<String> words, double[] weights) {

        private Query without(int from, int to) {
            List<String> others = new ArrayList<>(words);
            others.subList(from, to).clear();
            return new Query(others, IntStream.range(0, weights.length).filter(i -> i < from || i >= to)
                    .mapToDouble(i -> weights[i]).toArray());
        }
    }

    public static SearchCriteria of(String text, GeoPoint focus, AdminAreas wanted, ScoringWeights weights) {
        List<AccentedWord> typed = TextNormalizer.typedWords(
                BEFORE_HOUSE_NUMBER.matcher(TextNormalizer.normalize(text)).replaceFirst(""));
        List<String> words = TextNormalizer.queryWordsOfEach(typed.stream().map(AccentedWord::plain).toList()).stream()
                .flatMap(List::stream).toList();
        return new SearchCriteria(words, JoinedWords.of(typed),
                typed.stream().anyMatch(AccentedWord::hasAccents) ? typed : List.of(),
                TextNormalizer.numberedUnits(text),
                streetIn(typed), focus, wanted, weights);
    }

    private static String streetIn(List<AccentedWord> typed) {
        return isBehindHouse(typed.stream().map(AccentedWord::plain).toList(), typed.indexOf(PHO)) ? PHO.plain()
                : STREETS.stream().filter(typed::contains).findFirst().map(AccentedWord::plain).orElse("");
    }

    /** Behind nothing but numbers: "12/5" is two words. */
    private static boolean isBehindHouse(List<String> words, int position) {
        return position > 0 && words.subList(0, position).stream().allMatch(word -> Character.isDigit(word.charAt(0)));
    }

    /** With fewer of them to look at, for places that do not have the others. */
    public SearchCriteria withJoined(List<JoinedWords> joined) {
        return new SearchCriteria(words, joined, accented, units, street, focus, wanted, weights);
    }

    /** To look for the places that leave out the word for a street, or the kind of business before a brand, too. */
    public List<SearchCriteria> withoutKinds() {
        BusinessKind.Start business = BusinessKind.startOf(words);
        return Stream.of(without(words.indexOf(street), 1, ""), without(0, business == null ? 0 : business.length(), street))
                .flatMap(Optional::stream).toList();
    }

    /** Empty when there is nothing to leave out, or nothing after it. */
    private Optional<SearchCriteria> without(int from, int length, String street) {
        if (from < 0 || length == 0 || from + length == words.size()) {
            return Optional.empty();
        }
        List<String> others = new ArrayList<>(words);
        others.subList(from, from + length).clear();
        return Optional.of(new SearchCriteria(others, List.of(), accented, units, street, focus, wanted, weights));
    }

    /** The name of a street or a house without the word for a street, when it was not typed: "12 trần phú". */
    public String asTyped(String name) {
        // "Pho hang bac" can be a street too.
        boolean isTyped = !street.isEmpty() || accented.isEmpty() && words.indexOf(PHO.plain()) == 0;
        return isTyped ? name : BEFORE_STREET.matcher(name).replaceFirst("$1");
    }

    /**
     * @param starts where the name of the place can also start, see {@link NamePrefixes#startsOf}
     * @param wordWeights how much each query word counts, rare words count more
     * @param distanceKm from the focus, null when unknown
     */
    public Score score(PlaceText place, int starts, double[] wordWeights, Double distanceKm, AdminAreas areas) {
        for (JoinedWords together : joined) {
            if (place.has(together, words)) {
                return best(place, new Query(together.query(), together.weights(wordWeights)), starts, distanceKm, areas);
            }
        }
        return best(place, new Query(words, wordWeights), starts, distanceKm, areas);
    }

    /**
     * Also without the kind of a business before its name, see {@link BusinessKind}. The address can have a word of the
     * kind too: "nhà thuốc tây" in Quận Tây Hồ. Alone, the kind finds places with another word for it.
     */
    private Score best(PlaceText place, Query query, int starts, Double distanceKm, AdminAreas areas) {
        Score score = bestOfStreet(place, query, starts, distanceKm, areas);
        boolean isInName = score.match().compareTo(Score.MatchType.NAME) <= 0;
        BusinessKind.Start typed = isInName ? null : BusinessKind.startOf(query.words());
        if (typed == null) {
            return score;
        }
        Query name = query.without(0, typed.length());
        int start = place.afterKind(typed.kind());
        boolean isOfThatKind = start > 0 && typed.kind() != BusinessKind.SHOP;
        if (name.words().isEmpty()) {
            return isOfThatKind ? Collections.min(List.of(score, weights.score(Score.MatchType.FULL, 1, NOT_AS_TYPED,
                    focus != null, distanceKm, region(areas)))) : score;
        }
        if (!isOfThatKind && !place.isNamedLike(name.words(), start)) {
            return score;
        }
        Score named = bestOfStreet(place, name, starts | 1 << start, distanceKm, areas);
        // Places that have the typed kind in other words come before those without it, and a street is no business.
        double typedPart = named.match() == Score.MatchType.PARTIAL || start > 0 ? 1
                : name.words().getFirst().equals(street) ? 0 : (double) name.words().size() / query.words().size();
        return Collections.min(List.of(score, notByName(named, NOT_AS_TYPED * typedPart, distanceKm)));
    }

    /** Also without the word for a street, when the address leaves it out. */
    private Score bestOfStreet(PlaceText place, Query query, int starts, Double distanceKm, AdminAreas areas) {
        Score whole = score(place, query, starts, distanceKm, areas);
        int position = place.leftOutStreet(query.words(), street);
        if (position < 0) {
            return whole;
        }
        Score score = score(place, query.without(position, position + 1), starts, distanceKm, areas);
        return Collections.min(List.of(whole, isBehindHouse(query.words(), position)
                ? withPhrase(score, score.match(), NOT_AS_TYPED, distanceKm)
                : notByName(score, NOT_AS_TYPED, distanceKm)));
    }

    /** The score of a place that has only a part of the query, which is not enough to be what was typed. */
    private Score notByName(Score score, double kept, Double distanceKm) {
        return withPhrase(score, Collections.max(List.of(score.match(), Score.MatchType.FULL)), kept, distanceKm);
    }

    private Score score(PlaceText place, Query query, int starts, Double distanceKm, AdminAreas areas) {
        List<String> spelled = place.spelled(query.words());
        return weights.score(place.match(spelled, units, starts), place.coverage(query.words(), query.weights()),
                phrase(place, spelled, starts), focus != null, distanceKm, region(areas));
    }

    /** The words of a query with typing errors can be in the right order too, but that says less. */
    private static double phrase(PlaceText place, List<String> spelled, int starts) {
        List<String> corrected = place.corrected(spelled);
        double typed = place.phrase(spelled, starts);
        return corrected.equals(spelled)
                ? typed
                : Math.max(typed, place.phrase(corrected, starts) * PlaceText.TYPO);
    }

    /** Whether "đường" was typed with its accents and a name after it, but not that of "đường An Dương Vương". */
    public boolean namesStreet() {
        int position = accented.indexOf(STREET);
        return position >= 0 && position < accented.size() - 1
                && accented.stream().filter(word -> word.plain().equals(STREET.plain())).count() == 1;
    }

    /** Of a place that only has the word for a street as the "Dương" of its name: "Ánh Dương Trần Phú". */
    public Score withoutStreet(Score score, Double distanceKm) {
        return notByName(score, NOT_AS_TYPED, distanceKm);
    }

    /**
     * The score of a place that has the words but with other accents than the typed ones, while other places have the
     * typed ones: its name is not exactly what was typed.
     */
    public Score withOtherAccents(Score score, Double distanceKm) {
        Score.MatchType match = score.match() == Score.MatchType.EXACT ? Score.MatchType.NAME : score.match();
        return withPhrase(score, match, NOT_AS_TYPED, distanceKm);
    }

    /** @param kept how much of the phrase signal */
    private Score withPhrase(Score score, Score.MatchType match, double kept, Double distanceKm) {
        Score.Signals signals = score.signals();
        return weights.score(match, signals.text(), signals.phrase() * kept, focus != null, distanceKm,
                signals.region());
    }

    /** Null when no area was asked for. A place whose area is unknown counts as outside, like an unknown distance. */
    private Double region(AdminAreas areas) {
        if (wanted.equals(AdminAreas.UNKNOWN)) {
            return null;
        }
        return areas.agreementWith(wanted) == Agreement.SAME ? 1.0 : 0.0;
    }

    /** Whether a place with these units is known to be outside of what is wanted. */
    public boolean excludes(AdminAreas areas) {
        return !wanted.equals(AdminAreas.UNKNOWN) && areas.agreementWith(wanted) == Agreement.DIFFERENT;
    }

    /** Every word counts the same, for when nothing is known about how rare the words are. */
    public double[] equalWordWeights() {
        double[] equal = new double[words.size()];
        Arrays.fill(equal, 1);
        return equal;
    }
}
