package com.geosearch.search.model;

import com.geosearch.common.util.TextNormalizer;
import com.geosearch.common.util.TextNormalizer.AccentedWord;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Neighbouring words of a query that a place can have as one: "hb 24" for HB24, "daily mart" for DailyMart. A short
 * form at the end can also be the start of such a word: "coffee" of Coffeeholic, which is not only "cà phê".
 *
 * @param query the search words, with these as one
 * @param position of the first of them
 * @param count how many search words they are
 * @param shortForm whether it is one typed word, such as "hcm", which is three search words and the start of HCMUTE
 */
public record JoinedWords(List<String> query, int position, int count, boolean shortForm) {

    /** All that can be one word, the longest first. As they were typed: "moon coffee" is MoonCoffee. */
    static List<JoinedWords> of(List<AccentedWord> typed) {
        List<List<String>> words = TextNormalizer.queryWordsOfEach(typed.stream().map(AccentedWord::plain).toList());
        List<JoinedWords> found = new ArrayList<>();
        for (int count = Math.min(PlaceText.MAX_JOINED_WORDS, typed.size()); count > 0; count--) {
            for (int first = 0; first + count <= typed.size(); first++) {
                List<AccentedWord> together = typed.subList(first, first + count);
                String joined = together.stream().map(AccentedWord::plain).collect(Collectors.joining());
                boolean possible = count > 1
                        ? canBeOne(together, joined)
                        : first == typed.size() - 1 && !words.get(first).isEmpty() && !words.get(first).equals(List.of(joined))
                                && !TextNormalizer.isGluedUnit(joined);
                if (possible) {
                    List<String> query = flat(words.subList(0, first));
                    int position = query.size();
                    query.add(joined);
                    query.addAll(flat(words.subList(first + count, words.size())));
                    found.add(new JoinedWords(List.copyOf(query), position,
                            flat(words.subList(first, first + count)).size(), count == 1));
                }
            }
        }
        return List.copyOf(found);
    }

    /** With accents they are words of their own: "phở to" is no photo shop. "Phở 36" can be Pho36. */
    private static boolean canBeOne(List<AccentedWord> typed, String joined) {
        return PlaceText.canBeJoined(joined) && !TextNormalizer.isGluedUnit(joined)
                && !TextNormalizer.isSyllable(joined)
                && (joined.chars().anyMatch(Character::isDigit) || typed.stream().noneMatch(AccentedWord::hasAccents));
    }

    private static List<String> flat(List<List<String>> words) {
        return words.stream().flatMap(List::stream).collect(Collectors.toCollection(ArrayList::new));
    }

    public String text() {
        return query.get(position);
    }

    /** Whether more letters can follow, because it ends the query. */
    public boolean unfinished() {
        return position == query.size() - 1;
    }

    public boolean contains(int word) {
        return word >= position && word < position + count;
    }

    /** The weights of the words of {@link #query}, from those of the words that were typed. */
    double[] weights(double[] typed) {
        double[] weights = new double[query.size()];
        for (int i = 0; i < typed.length; i++) {
            weights[contains(i) ? position : i < position ? i : i - count + 1] += typed[i];
        }
        return weights;
    }
}
