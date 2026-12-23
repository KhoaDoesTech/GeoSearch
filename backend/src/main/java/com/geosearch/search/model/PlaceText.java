package com.geosearch.search.model;

import com.geosearch.common.util.TextNormalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * The words of a place, name first and then address, and how well a query matches them. Every method that takes
 * {@code starts} also reads the name from those positions, see {@link NamePrefixes#startsOf}. Every search runs these
 * methods on hundreds of places, so they walk the words by position instead of copying them.
 *
 * @param displayLength of name and address. The words after them are other names of the area.
 * @param displayHash of the words of name and address, see {@link #looksLike}
 */
public record PlaceText(List<String> words, int nameLength, int displayLength, int displayHash) {

    /** What a word counts when only its start was typed, compared to 1 for the whole word. */
    public static final double UNFINISHED_WORD = 0.7;

    /** What a word counts when it is one typo away. */
    public static final double TYPO = 0.6;

    /** How many words of a place can be typed as one: "nhathuochoamai". */
    public static final int MAX_JOINED_WORDS = 4;

    private static final int MIN_TYPO_LENGTH = 4;
    private static final int MIN_JOINED_LENGTH = 3;

    /** Together less than a phrase without gaps in the address, 0.6. */
    private static final double IN_ORDER_WITH_GAPS = 0.4;
    private static final double NEIGHBOURS = 0.2;

    public static PlaceText of(String name, String address) {
        return of(name, address, "");
    }

    /** @param otherNames of the area, by which the place can be found as well */
    public static PlaceText of(String name, String address, String otherNames) {
        List<String> nameWords = TextNormalizer.searchWords(name);
        List<String> addressWords = TextNormalizer.searchWords(address);
        // Millions of places share a few thousand words, so each word is kept in memory once.
        List<String> words = Stream.of(nameWords, addressWords, TextNormalizer.searchWords(otherNames))
                .flatMap(List::stream)
                .map(String::intern)
                .toList();
        int displayLength = nameWords.size() + addressWords.size();
        return new PlaceText(words, nameWords.size(), displayLength, words.subList(0, displayLength).hashCode());
    }

    /** The words of the name. */
    public List<String> name() {
        return words.subList(0, nameLength);
    }

    /** Whether a list would show both the same: the same name and the same address. */
    public boolean looksLike(PlaceText other) {
        return nameLength == other.nameLength && displayHash == other.displayHash
                && words.subList(0, displayLength).equals(other.words.subList(0, other.displayLength));
    }

    /** Words with digits are never corrected: "tl963" and "tl965" are different places. */
    public static boolean allowsTypo(String typed) {
        if (typed.length() < MIN_TYPO_LENGTH) {
            return false;
        }
        for (int i = 0; i < typed.length(); i++) {
            if (!Character.isLetter(typed.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    /** Digits alone are never split: "196" is not "19 6". */
    public static boolean canBeJoined(String typed) {
        if (typed.length() < MIN_JOINED_LENGTH) {
            return false;
        }
        for (int i = 0; i < typed.length(); i++) {
            if (!Character.isDigit(typed.charAt(i))) {
                return true;
            }
        }
        return false;
    }

    /**
     * The query with the spaces this place has: "nhathuoc" becomes [nha, thuoc] for Nhà Thuốc Hoa Mai. Words that the
     * place has as they were typed stay.
     */
    List<String> spelled(List<String> query) {
        List<String> spelled = null;
        for (int i = 0; i < query.size(); i++) {
            List<String> parts = parts(query.get(i), i == query.size() - 1);
            if (parts != null && spelled == null) {
                spelled = new ArrayList<>(query.subList(0, i));
            }
            if (spelled != null) {
                spelled.addAll(parts == null ? List.of(query.get(i)) : parts);
            }
        }
        return spelled == null ? query : spelled;
    }

    /** Neighbouring words of this place that together are the typed word, null when there are none. */
    private List<String> parts(String typed, boolean unfinished) {
        if (!canBeJoined(typed) || hasMatch(0, words.size(), typed, unfinished)) {
            return null;
        }
        for (int position = 0; position < words.size(); position++) {
            // The first part has to be a whole word, which rules out most positions right away.
            if (typed.startsWith(words.get(position))) {
                List<String> parts = partsFrom(position, typed, unfinished);
                if (!parts.isEmpty()) {
                    return parts;
                }
            }
        }
        return null;
    }

    private List<String> partsFrom(int position, String typed, boolean unfinished) {
        List<String> parts = new ArrayList<>();
        String rest = typed;
        for (int i = position; i < Math.min(position + MAX_JOINED_WORDS, words.size()); i++) {
            String word = words.get(i);
            if (unfinished && !parts.isEmpty() && word.startsWith(rest)) {
                parts.add(rest);
                return parts;
            }
            if (!rest.startsWith(word)) {
                return List.of();
            }
            parts.add(word);
            rest = rest.substring(word.length());
            if (rest.isEmpty()) {
                return parts;
            }
        }
        return List.of();
    }

    /** How much a match starting at this position of {@link #words} says about the place. */
    public double strengthAt(int position, int starts) {
        if (startsName(position, starts)) {
            return 1.0;
        }
        return position == nameLength ? 0.8 : 0.6;
    }

    Score.MatchType match(List<String> query, int starts) {
        if (isName(query, 0) || isQuery(query, 0, displayLength)) {
            return Score.MatchType.EXACT;
        }
        for (int start = 1; start < nameLength; start++) {
            if (startsName(start, starts) && isName(query, start)) {
                return Score.MatchType.EXACT;
            }
        }
        if (hasAll(0, nameLength, query)) {
            return Score.MatchType.NAME;
        }
        return hasAll(0, words.size(), query) ? Score.MatchType.FULL : Score.MatchType.PARTIAL;
    }

    private boolean isName(List<String> query, int start) {
        return isQuery(query, start, nameLength);
    }

    /** Whether the words from {@code from} to before {@code to} are the query. */
    private boolean isQuery(List<String> query, int from, int to) {
        return query.size() == to - from && startsQuery(query, from, to);
    }

    /** Whether the words from {@code from} to before {@code to} are the first words of the query. */
    private boolean startsQuery(List<String> query, int from, int to) {
        for (int i = from; i < to; i++) {
            if (!words.get(i).equals(query.get(i - from))) {
                return false;
            }
        }
        return true;
    }

    /**
     * Share of the query words found in this place, each counted by its weight. The last query word may be unfinished,
     * and a word may have one typo or stand for several words that were typed without a space.
     */
    double coverage(List<String> query, double[] wordWeights) {
        double matched = 0;
        double total = 0;
        for (int i = 0; i < query.size(); i++) {
            matched += wordWeights[i] * bestMatch(query.get(i), i == query.size() - 1);
            total += wordWeights[i];
        }
        return total == 0 ? 0 : matched / total;
    }

    private double bestMatch(String typed, boolean unfinished) {
        boolean correctable = allowsTypo(typed);
        double best = 0;
        for (int i = 0; i < words.size(); i++) {
            String word = words.get(i);
            double match = wordMatch(word, typed, unfinished);
            if (match == 0 && correctable && best < TYPO) {
                match = typoMatch(word, typed);
            }
            best = Math.max(best, match);
            if (best == 1) {
                return best;
            }
        }
        return Math.max(best, joinedMatch(typed, unfinished));
    }

    /**
     * How well the whole query matches in sequence, by the best position. 0 when the order of the words differs. The
     * sequence lies in the name or in the address, and only runs from one into the other when it starts where the name
     * starts: "Cafe Cho" on a street of "Phường 1" is not a match for "chợ phường". A query of several parts, as
     * "nhà thuốc quận 5", counts by its order and by the words that stay neighbours, so that "Phường 5, Quận 8" is a
     * weaker match for it than "Phường 8, Quận 5".
     */
    double phrase(List<String> query, int starts) {
        double best = 0;
        for (int position = 0; position <= words.size() - query.size(); position++) {
            if (startsName(position, starts) || position >= nameLength || position + query.size() <= nameLength) {
                best = Math.max(best, strengthAt(position, starts) * matchAt(position, query));
            }
        }
        double withGaps = startsWithWord(query.getFirst(), starts)
                ? matchInOrder(0, words.size(), query)
                : Math.max(matchInOrder(0, nameLength, query), matchInOrder(nameLength, words.size(), query));
        double inParts = IN_ORDER_WITH_GAPS * withGaps + NEIGHBOURS * neighbours(query);
        return Math.max(best, Math.max(inParts, nameThenMore(query, starts)));
    }

    /** Share of the neighbouring query words that are neighbours in the name or in the address as well. */
    private double neighbours(List<String> query) {
        int last = query.size() - 1;
        if (last < 2) {
            return 0;
        }
        double kept = 0;
        for (int i = 0; i < last; i++) {
            kept += neighbours(query.get(i), query.get(i + 1), i + 1 == last);
        }
        return kept / last;
    }

    private double neighbours(String first, String second, boolean mayBeUnfinished) {
        double best = 0;
        for (int i = 0; i < words.size() - 1 && best < 1; i++) {
            if (i + 1 != nameLength && words.get(i).equals(first)) {
                best = Math.max(best, wordMatch(words.get(i + 1), second, mayBeUnfinished));
            }
        }
        return best;
    }

    /**
     * The share of the query that the whole name is, when the query starts with it and goes on, as "chợ phượng hà nội"
     * does for Chợ Phượng, also when its address is not known. 0 otherwise, and for a name of one word, which says
     * too little to be this place.
     */
    private double nameThenMore(List<String> query, int starts) {
        for (int start = 0; start < nameLength; start++) {
            int length = nameLength - start;
            if (startsName(start, starts) && length >= 2 && length < query.size()
                    && startsQuery(query, start, nameLength)) {
                return (double) length / query.size();
            }
        }
        return 0;
    }

    private static boolean startsName(int position, int starts) {
        return position == 0 || position < Integer.SIZE && (starts & 1 << position) != 0;
    }

    private boolean startsWithWord(String word, int starts) {
        for (int position = 0; position < nameLength; position++) {
            if (startsName(position, starts) && words.get(position).equals(word)) {
                return true;
            }
        }
        return false;
    }

    private double matchAt(int position, List<String> query) {
        int last = query.size() - 1;
        return startsQuery(query, position, position + last)
                ? wordMatch(words.get(position + last), query.get(last), true)
                : 0;
    }

    /** The query words in their order from {@code from} to before {@code to}, with other words between them. */
    private double matchInOrder(int from, int to, List<String> query) {
        int last = query.size() - 1;
        int position = from;
        for (int i = 0; i < last; i++) {
            while (position < to && !words.get(position).equals(query.get(i))) {
                position++;
            }
            if (position++ >= to) {
                return 0;
            }
        }
        double best = 0;
        for (; position < to; position++) {
            best = Math.max(best, wordMatch(words.get(position), query.get(last), true));
        }
        return best;
    }

    /** Whether every query word is one of these words, the last one possibly unfinished. */
    private boolean hasAll(int from, int to, List<String> query) {
        for (int i = 0; i < query.size(); i++) {
            if (!hasMatch(from, to, query.get(i), i == query.size() - 1)) {
                return false;
            }
        }
        return true;
    }

    private boolean hasMatch(int from, int to, String typed, boolean unfinished) {
        for (int i = from; i < to; i++) {
            if (wordMatch(words.get(i), typed, unfinished) > 0) {
                return true;
            }
        }
        return false;
    }

    private static double wordMatch(String word, String typed, boolean mayBeUnfinished) {
        if (word.equals(typed)) {
            return 1;
        }
        return mayBeUnfinished && word.startsWith(typed) ? UNFINISHED_WORD : 0;
    }

    private double joinedMatch(String typed, boolean unfinished) {
        List<String> parts = parts(typed, unfinished);
        if (parts == null) {
            return 0;
        }
        return words.contains(parts.getLast()) ? 1 : UNFINISHED_WORD;
    }

    /** The first letter has to be right, as in the fuzzy search of the keyword index. */
    private static double typoMatch(String word, String typed) {
        return word.charAt(0) == typed.charAt(0) && oneEditApart(word, typed) ? TYPO : 0;
    }

    /** One letter changed, added or removed, or two neighbours swapped. */
    private static boolean oneEditApart(String a, String b) {
        if (a.length() < b.length()) {
            return oneEditApart(b, a);
        }
        if (a.length() - b.length() > 1) {
            return false;
        }
        int same = 0;
        while (same < b.length() && a.charAt(same) == b.charAt(same)) {
            same++;
        }
        if (a.length() > b.length()) {
            return a.regionMatches(same + 1, b, same, b.length() - same);
        }
        if (same == a.length()) {
            return false;
        }
        boolean swapped = same + 1 < a.length() && a.charAt(same) == b.charAt(same + 1)
                && a.charAt(same + 1) == b.charAt(same) && a.regionMatches(same + 2, b, same + 2, a.length() - same - 2);
        return swapped || a.regionMatches(same + 1, b, same + 1, a.length() - same - 1);
    }
}
