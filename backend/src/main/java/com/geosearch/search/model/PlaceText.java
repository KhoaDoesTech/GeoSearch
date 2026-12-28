package com.geosearch.search.model;

import com.geosearch.common.util.TextNormalizer;
import com.geosearch.common.util.TextNormalizer.AccentedWord;
import com.geosearch.common.util.TextNormalizer.NumberedUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * The words of a place, name first and then address, and how well a query matches them. Every method that takes
 * {@code starts} also reads the name from those positions, see {@link NamePrefixes#startsOf}. Every search runs these
 * methods on hundreds of places, so they walk the words by position instead of copying them.
 *
 * @param firstLetters of the words, which rule out most of them without reading each
 * @param displayLength of name and address. After them come other names of the area, synonyms, and address and name once more
 *         when they have words that are compared in another spelling, see {@link TextNormalizer.Spellings}.
 * @param written where the words in another spelling start. The number of words when there are none.
 * @param writtenName the same for those of the name, up to the end
 * @param displayHash of the words of name and address, see {@link #looksLike}
 */
public record PlaceText(
        List<String> words, String firstLetters, int nameLength, int displayLength, int written, int writtenName,
        int displayHash) {

    /** What a word counts when only its start was typed, compared to 1 for the whole word. */
    public static final double UNFINISHED_WORD = 0.7;

    public static final double TYPO = 0.6;

    /** How many words of a place can be typed as one: "nhathuochoamai". */
    public static final int MAX_JOINED_WORDS = 4;

    private static final int MIN_TYPO_LENGTH = 4;
    private static final int MIN_JOINED_LENGTH = 3;

    /** Together less than a phrase without gaps in the address, 0.6. */
    private static final double IN_ORDER_WITH_GAPS = 0.4;
    private static final double NEIGHBOURS = 0.2;

    /** A number and two words of a street, or "12/5" and one. Less can be anything. */
    private static final int HOUSE_WORDS = 3;

    /** The first words of "quận", "phường", "thành phố", "thị xã", "huyện", "xã", "tỉnh", "đường" and "phố". */
    private static final Set<String> AREAS =
            Set.of("quan", "phuong", "thanh", "thi", "huyen", "xa", "tinh", "duong", "pho");
    private static final Set<String> STREETS = Set.of("duong", "pho");

    /** @param otherNames of the area, by which the place can be found as well */
    public static PlaceText of(String name, String address, String otherNames) {
        TextNormalizer.Spellings ofName = TextNormalizer.spellings(name);
        TextNormalizer.Spellings ofAddress = TextNormalizer.spellings(address);
        List<String> areas = TextNormalizer.searchWords(otherNames);
        List<String> alternatives = Stream.of(ofName.search(), ofAddress.search(), areas)
                .map(TextNormalizer::alternatives).distinct().flatMap(List::stream).map(AccentedWord::plain).toList();
        // Millions of places share a few thousand words, so each word is kept in memory once.
        List<String> words = Stream.of(
                        ofName.search(), ofAddress.search(), areas, alternatives, ofAddress.written(), ofName.written())
                .flatMap(List::stream)
                .map(String::intern)
                .toList();
        int nameLength = ofName.search().size();
        int displayLength = nameLength + ofAddress.search().size();
        int writtenName = words.size() - ofName.written().size();
        String firstLetters = words.stream().map(word -> word.substring(0, 1)).collect(Collectors.joining());
        return new PlaceText(words, firstLetters, nameLength, displayLength,
                writtenName - ofAddress.written().size(), writtenName, words.subList(0, displayLength).hashCode());
    }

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

    /** Where the name goes on after this kind of business, in any of its words. 0 when it does not start with it. */
    int afterKind(BusinessKind kind) {
        BusinessKind.Start own = BusinessKind.startOf(name());
        if (own == null) {
            return nameLength > 1 && kind.hasInitials(words.getFirst()) ? 1 : 0;
        }
        return own.kind() == kind ? own.length() : 0;
    }

    /**
     * Whether the name goes on like the query from there. One syllable is not enough: "bình thạnh" is no "Bình Minh
     * Mobile", but "zenmart bình thạnh" is ZenMart. With a word for an area, the next one has to follow: "quận" and
     * "quận 5" are no "Quán Ăn 7". A place of another kind is another one: "Nhà Thuốc Hoa Mai" for "Nha Trang".
     */
    boolean isNamedLike(List<String> query, int from) {
        BusinessKind.Start kind = BusinessKind.startOf(words.subList(from, nameLength));
        if (from == nameLength || kind != null && !kind.equals(BusinessKind.startOf(query))) {
            return false;
        }
        List<String> typed = corrected(spelled(query));
        boolean needsNext = typed.size() > 1 && from + 1 < nameLength && TextNormalizer.isSyllable(typed.getFirst());
        return matchOf(from, typed.getFirst(), typed.size() == 1) > 0
                && (!needsNext || hasMatch(from + 1, nameLength, typed.get(1), typed.size() == 2)
                        || hasMatch(writtenName, words.size(), typed.get(1), typed.size() == 2))
                && (!AREAS.contains(typed.getFirst()) || typed.size() > 1
                        && neighbours(typed.get(0), typed.get(1), false, nameLength, false) > 0);
    }

    /**
     * Where the query has this word for a street and the address does not: "12 Lê Lợi" is on "đường Lê Lợi". -1
     * otherwise. A street with a number is not written without it, "Đường số 5", but one named after a day is:
     * "336 3 Tháng 2".
     */
    int leftOutStreet(List<String> query, String street) {
        int position = query.indexOf(street);
        if (position < 0 || position == query.size() - 1) {
            return -1;
        }
        String name = query.get(position + 1);
        boolean isUnfinished = position + 2 == query.size();
        boolean isDay = !isUnfinished && query.get(position + 2).equals("thang");
        // The word of "Thành phố" and "Bình Dương" is not the one for this street.
        if (name.equals("so") || hasDigit(name) && !isDay
                || neighbours(street, name, isUnfinished, words.size(), false) > 0) {
            return -1;
        }
        for (int i = nameLength; i < displayLength; i++) {
            if (startsStreet(i) && matchOf(i, name, isUnfinished) > 0) {
                return position;
            }
        }
        return -1;
    }

    /** At the start of the address, after a house number or after another word for a street: "Phố Hàng Bạc". */
    private boolean startsStreet(int position) {
        if (position == nameLength) {
            return true;
        }
        // The 4 of "Phường 4" is no house, and "Thành phố" no street.
        boolean isInArea = position - 1 > nameLength && AREAS.contains(words.get(position - 2));
        String before = words.get(position - 1);
        return !isInArea && (hasDigit(before) || STREETS.contains(before));
    }

    private static boolean hasDigit(String word) {
        return word.chars().anyMatch(Character::isDigit);
    }

    /** Whether this place has some words of the query only as one: "hb 24" is HB24, but not 25 Lê Lợi. */
    boolean has(JoinedWords joined, List<String> query) {
        return hasOnly(joined, query, nameLength) || hasOnly(joined, query, words.size());
    }

    /** The name counts by itself: "vn" is the start of VNPT, also with "Việt Nam" in its address. */
    private boolean hasOnly(JoinedWords joined, List<String> query, int to) {
        return hasMatch(0, to, joined.text(), joined.unfinished()) && !hasAll(0, to, query);
    }

    /** The query with the words of this place instead of those that are one typo away. The same list without any. */
    List<String> corrected(List<String> query) {
        List<String> corrected = null;
        for (int i = 0; i < query.size(); i++) {
            String typed = query.get(i);
            if (allowsTypo(typed) && !hasMatch(0, words.size(), typed, i == query.size() - 1)) {
                String meant = meantWord(typed, i == 0 ? "" : (corrected == null ? query : corrected).get(i - 1),
                        i + 1 == query.size() ? "" : query.get(i + 1));
                if (meant != null) {
                    corrected = corrected == null ? new ArrayList<>(query) : corrected;
                    corrected.set(i, meant);
                }
            }
        }
        return corrected == null ? query : corrected;
    }

    /** "Haong" is the "hoàng" of "Cửa Hàng Đinh Tiên Hoàng" after "tien", and the "hàng" after "cua". */
    private String meantWord(String typed, String before, String after) {
        String meant = null;
        int most = -1;
        for (int i = next(0, typed); i < words.size(); i = next(i + 1, typed)) {
            if (typoOf(i, typed) > 0) {
                int neighbours = (i > 0 && words.get(i - 1).equals(before) ? 1 : 0)
                        + (i + 1 < words.size() && words.get(i + 1).equals(after) ? 1 : 0);
                if (neighbours > most) {
                    meant = words.get(i);
                    most = neighbours;
                }
            }
        }
        return meant;
    }

    /** Neighbouring words of this place that together are the typed word, null when there are none. */
    private List<String> parts(String typed, boolean unfinished) {
        if (!canBeJoined(typed) || hasMatch(0, words.size(), typed, unfinished)) {
            return null;
        }
        for (int position = next(0, typed); position < words.size(); position = next(position + 1, typed)) {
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
        if (startsName(position, starts) || position == writtenName) {
            return 1.0;
        }
        return position == nameLength ? 0.8 : 0.6;
    }

    /** @param units of the query, whose number has to be next to them: "Quán Ăn 5" is not in "Quận 5" */
    Score.MatchType match(List<String> query, List<NumberedUnit> units, int starts) {
        if (!hasUnits(units, words.size())) {
            return Score.MatchType.PARTIAL;
        }
        if (isName(query, 0) || isQuery(query, 0, displayLength)) {
            return Score.MatchType.EXACT;
        }
        for (int start = 1; start < nameLength; start++) {
            if (startsName(start, starts) && isName(query, start)) {
                return Score.MatchType.EXACT;
            }
        }
        if ((isNameOf(0, nameLength, query) || isNameOf(writtenName, words.size(), query))
                && hasUnits(units, nameLength)) {
            return Score.MatchType.NAME;
        }
        if (!hasAll(0, words.size(), query)) {
            return Score.MatchType.PARTIAL;
        }
        // Who types "12 le loi" looks for the address, so it counts like a name.
        return isHouse(query) ? Score.MatchType.NAME : Score.MatchType.FULL;
    }

    /** Whether the query starts with the house and the street of this place: "12 le loi" is "Số 12 đường Lê Lợi". */
    private boolean isHouse(List<String> query) {
        if (query.size() < HOUSE_WORDS || !startsWithDigit(query.getFirst())) {
            return false;
        }
        if (isHouseAt(0, query)) {
            return true;
        }
        // The other spellings of an address start with the same word: "285 3/2" is "285 Đường 3 Tháng 2".
        int[] starts = IntStream.concat(IntStream.of(nameLength), IntStream.range(written, writtenName)
                .filter(i -> words.get(i).equals(words.get(nameLength)) && !AREAS.contains(words.get(i - 1)))).toArray();
        return Arrays.stream(starts).noneMatch(this::isDayAt)
                && Arrays.stream(starts).anyMatch(start -> isHouseAt(start, query));
    }

    /** "3 Tháng 2, Quận 10" has no house number, "12 Thăng Long" has one. */
    private boolean isDayAt(int position) {
        return isAt(position + 1, "thang") && position + 2 < words.size() && startsWithDigit(words.get(position + 2));
    }

    private boolean isHouseAt(int position, List<String> query) {
        int at = !isAt(position, "so") ? position : isAt(position + 1, "nha") ? position + 2 : position + 1;
        for (int i = 0; i < HOUSE_WORDS; i++, at++) {
            boolean isLeftOut = i > 0 && at < words.size() && STREETS.contains(words.get(at)) && !isAt(at, query.get(i));
            at += isLeftOut ? 1 : 0;
            if (at >= words.size() || matchOf(at, query.get(i), i == query.size() - 1) == 0) {
                return false;
            }
        }
        return true;
    }

    private boolean isAt(int position, String word) {
        return position < words.size() && hasFirstLetter(position, word) && words.get(position).equals(word);
    }

    private boolean hasFirstLetter(int position, String word) {
        return firstLetters.charAt(position) == word.charAt(0);
    }

    /** The next position from there on where this word can be, the number of words when there is none. */
    private int next(int from, String word) {
        int position = firstLetters.indexOf(word.charAt(0), from);
        return position < 0 ? words.size() : position;
    }

    private static boolean startsWithDigit(String word) {
        return Character.isDigit(word.charAt(0));
    }

    /** Also from the name into the address: "kim phuong 12" can be Nhà Thuốc Kim Phượng, 12 Nguyễn Trãi. */
    private boolean hasUnits(List<NumberedUnit> units, int to) {
        return units.stream()
                .allMatch(unit -> neighbours(unit.kind(), unit.number(), unit.unfinished(), to, true) > 0);
    }

    private boolean isName(List<String> query, int start) {
        return isQuery(query, start, nameLength);
    }

    private boolean isQuery(List<String> query, int from, int to) {
        return query.size() == to - from && startsQuery(query, from, to);
    }

    /** Whether the words from {@code from} to before {@code to} are the first words of the query. */
    private boolean startsQuery(List<String> query, int from, int to) {
        for (int i = from; i < to; i++) {
            if (!isAt(i, query.get(i - from))) {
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
        for (int i = next(0, typed); i < words.size(); i = next(i + 1, typed)) {
            double match = matchOf(i, typed, unfinished);
            if (match == 0 && correctable && best < TYPO) {
                match = typoOf(i, typed);
            }
            best = Math.max(best, match);
            if (best == 1) {
                return best;
            }
        }
        // A word of the place that starts with the typed one rules out that several words were joined.
        return best >= UNFINISHED_WORD ? best : Math.max(best, joinedMatch(typed, unfinished));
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
        String first = query.getFirst();
        int last = words.size() - query.size();
        for (int position = next(0, first); position <= last; position = next(position + 1, first)) {
            if (startsName(position, starts) || position >= nameLength || position + query.size() <= nameLength) {
                best = Math.max(best, strengthAt(position, starts) * matchAt(position, query));
            }
        }
        double withGaps = startsWithWord(first, starts)
                ? matchInOrder(0, written, query)
                : Math.max(matchInOrder(0, nameLength, query), matchInOrder(nameLength, written, query));
        double withGapsAsWritten = Math.max(
                matchInOrder(written, writtenName, query), matchInOrder(writtenName, words.size(), query));
        double inParts = IN_ORDER_WITH_GAPS * Math.max(withGaps, withGapsAsWritten) + NEIGHBOURS * neighbours(query);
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
            kept += neighbours(query.get(i), query.get(i + 1), i + 1 == last, words.size(), false);
        }
        return kept / last;
    }

    /**
     * How well the two words match next to each other before {@code to}.
     *
     * @param across whether the first can end the name and the second start the address
     */
    private double neighbours(String first, String second, boolean mayBeUnfinished, int to, boolean across) {
        double best = 0;
        for (int i = next(0, first); i < to - 1 && best < 1; i = next(i + 1, first)) {
            if ((across || i + 1 != nameLength) && isAt(i, first)) {
                best = Math.max(best, matchOf(i + 1, second, mayBeUnfinished));
            }
        }
        return best;
    }

    /**
     * 1 when the query is the whole name and then a part of the address, as "chợ phượng hà nội" is for Chợ Phượng. The
     * share of the query that the name is when its address does not have the rest or is not known. 0 otherwise, and for
     * a name of one word, which says too little to be this place.
     */
    private double nameThenMore(List<String> query, int starts) {
        for (int start = 0; start < nameLength; start++) {
            int length = nameLength - start;
            if (startsName(start, starts) && length >= 2 && length < query.size()
                    && startsQuery(query, start, nameLength)) {
                double share = (double) length / query.size();
                return share + (1 - share) * matchInOrder(nameLength, written, query.subList(length, query.size()));
            }
        }
        return 0;
    }

    private static boolean startsName(int position, int starts) {
        return position == 0 || position < Integer.SIZE && (starts & 1 << position) != 0;
    }

    private boolean startsWithWord(String word, int starts) {
        for (int position = 0; position < nameLength; position++) {
            if (startsName(position, starts) && isAt(position, word)) {
                return true;
            }
        }
        return false;
    }

    private double matchAt(int position, List<String> query) {
        int last = query.size() - 1;
        return startsQuery(query, position, position + last)
                ? matchOf(position + last, query.get(last), true)
                : 0;
    }

    /** The query words in their order from {@code from} to before {@code to}, with other words between them. */
    private double matchInOrder(int from, int to, List<String> query) {
        int last = query.size() - 1;
        int position = from;
        for (String word : query.subList(0, last)) {
            position = next(position, word);
            while (position < to && !words.get(position).equals(word)) {
                position = next(position + 1, word);
            }
            if (position++ >= to) {
                return 0;
            }
        }
        double best = 0;
        String unfinished = query.get(last);
        for (position = next(position, unfinished); position < to; position = next(position + 1, unfinished)) {
            best = Math.max(best, matchOf(position, unfinished, true));
        }
        return best;
    }

    /**
     * In another order an unfinished last word has to follow the one before it: "bình minh nhà sá" is "Nhà Sách Bình
     * Minh", but "hoàng văn thụ" is not "Nhà Thuốc Vạn Xuân Đinh Tiên Hoàng".
     */
    private boolean isNameOf(int from, int to, List<String> query) {
        int last = query.size() - 1;
        return hasAll(from, to, query)
                && (hasMatch(from, to, query.get(last), false) || matchInOrder(from, to, query) > 0
                        || neighbours(query.get(last - 1), query.get(last), true, to, false) > 0);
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
        for (int i = next(from, typed); i < to; i = next(i + 1, typed)) {
            if (matchOf(i, typed, unfinished) > 0) {
                return true;
            }
        }
        return false;
    }

    private double matchOf(int position, String typed, boolean mayBeUnfinished) {
        if (!hasFirstLetter(position, typed)) {
            return 0;
        }
        String word = words.get(position);
        if (word.length() == typed.length()) {
            return word.equals(typed) ? 1 : 0;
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
    private double typoOf(int position, String typed) {
        return hasFirstLetter(position, typed) && oneEditApart(words.get(position), typed) ? TYPO : 0;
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
