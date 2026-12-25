package com.geosearch.search.service;

import com.geosearch.common.util.TextNormalizer.AccentedWord;
import com.geosearch.geography.model.AdminAreas;
import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * A part of an address: a street without its kind, and a house in it.
 *
 * @param number empty when it is not known. "15 Kiệt 72" and "K72/15" are both [72, 15]
 * @param written the whole part, and without its kind and its floor: "Vincom Đồng Khởi" of "Tầng trệt Vincom Center
 *         Đồng Khởi"
 * @param isArea whether it has streets of its own, such as a hamlet or a market
 * @param units the wards and larger units that have this name too
 */
record Street(List<String> number, PlaceName name, List<PlaceName> written, boolean isArea, List<AdminAreas> units) {

    /** By their first word. */
    private static final Map<String, List<AccentedWord>> KINDS = Stream.of("đường", "phố", "đl", "đại lộ", "công trường")
            .map(kind -> Stream.of(kind.split(" ")).map(AccentedWord::of).toList())
            .collect(Collectors.toUnmodifiableMap(kind -> kind.getFirst().plain(), Function.identity()));
    /** Kinds that belong to the name of the street. */
    private static final List<List<String>> ROADS = List.of(List.of("quoc", "lo"), List.of("tinh", "lo"),
            List.of("huong", "lo"), List.of("xa", "lo"));
    private static final Pattern NUMBER = Pattern.compile("(km|[a-z])?\\d.*");
    private static final Set<String> ALLEYS = Set.of("hem", "ngo", "ng", "ngach", "kiet");
    /** "K72/15" */
    private static final Pattern ALLEY_NUMBER = Pattern.compile("^[kh](?=\\d+$)");
    private static final Set<AccentedWord> UNITS = Set.of(AccentedWord.of("phường"), AccentedWord.of("quận"));
    /** "Xóm Chiếu" and "Ấp Bắc" are streets. */
    private static final Pattern AREA =
            Pattern.compile("(thon|khu pho|to dan pho|khu dan cu|khu do thi|khu tap the|cu xa) .*"
                    + "|(ap|xom|khom|to|kp|tdp|buon|ban) ?\\d+[a-z]?");
    private static final List<String> ESTATE = List.of("khu", "do", "thi");
    private static final Set<String> FLOORS = Set.of("tang", "lau");
    private static final String NUMBER_WORD = "so";
    /** "2 Bis" and "127 A" */
    private static final Pattern PART_OF_NUMBER = Pattern.compile("bis|[a-h]");
    private static final String MONTH = "thang";
    /** Fewer words can be anything: "Số 5" is a branch, and "Đồng Khởi" is not "Vincom Đồng Khởi". A kind or a house is one. */
    private static final int CLEAR_WORDS = 3;

    static Street of(String part, List<AdminAreas> units) {
        PlaceName words = PlaceName.of(part);
        House house = lastHouse(words);
        int start = afterKind(words, house);
        int last = start;
        // "12 Lê Lợi P. Bến Nghé" has no comma before its ward.
        while (last < words.size() && !UNITS.contains(words.accentedWord(last))) {
            last++;
        }
        PlaceName name = words.part(start, last);
        int end = last;
        int afterKind = words.hasAt(0, ESTATE) ? ESTATE.size() : words.lengthOfKind();
        int afterFloor = FLOORS.contains(words.wordOrEmpty(afterKind)) ? afterKind + 2 : afterKind;
        List<PlaceName> written = Stream.of(0, afterFloor).distinct()
                .filter(from -> end - from >= ((from > 0 ? afterKind > 0 : !house.number.isEmpty())
                        ? CLEAR_WORDS - 1 : CLEAR_WORDS))
                .map(from -> words.part(from, end)).toList();
        return new Street(house.number, name, written, isArea(name) || house.number.isEmpty() && words.isLandmark(),
                house.number.isEmpty() ? units : List.of());
    }

    /** Whether another street in these areas can be in it. */
    boolean canHaveStreetsIn(AdminAreas areas) {
        return isArea || units.stream().anyMatch(areas::canBeIn);
    }

    private record House(List<String> number, int end) {
    }

    /** What is written before it is no street: "Lô 5 Đường số 7", "Km 12 Quốc lộ 13", "Vincom Plaza 910A Ngô Quyền". */
    private static House lastHouse(PlaceName words) {
        House last = new House(List.of(), 0);
        for (int i = 0; i < words.size(); i = Math.max(i + 1, last.end)) {
            House house = isNumberOfRoad(words, i) ? last : houseAt(words, i);
            last = house.number.isEmpty() ? last : house;
        }
        return last;
    }

    /** "Đường số 8 Linh Trung", "Quốc lộ 1K đoạn Linh Xuân" and "3 Tháng 2 nối dài" have no house number. */
    private static boolean isNumberOfRoad(PlaceName words, int i) {
        int before = i > 1 && words.word(i - 1).equals(NUMBER_WORD) ? i - 2 : i - 1;
        return before >= 0 && (lengthOfKind(words, before) > 0 || words.word(before).equals(MONTH)
                || ROADS.stream().anyMatch(road -> before > 0 && words.hasAt(before - 1, road)));
    }

    /** The number from there on, up to its street. In an alley the inner number comes first: "15 Kiệt 72". */
    private static House houseAt(PlaceName words, int from) {
        LinkedList<List<String>> numbers = new LinkedList<>(List.of(new ArrayList<>()));
        int i = afterNumberWord(words, from);
        while (i + 1 < words.size()) {
            if (isNumber(words, i) && !isDay(words, i)) {
                numbers.getFirst().add(ALLEY_NUMBER.matcher(words.word(i)).replaceFirst(""));
            } else if (!numbers.getFirst().isEmpty() && PART_OF_NUMBER.matcher(words.word(i)).matches()
                    && !words.accentedWord(i).hasAccents()) {
                numbers.getFirst().add(numbers.getFirst().removeLast() + words.word(i));
            } else if (ALLEYS.contains(words.word(i)) && isNumber(words, i + 1)) {
                numbers.addFirst(new ArrayList<>());
            } else {
                break;
            }
            i++;
        }
        return new House(numbers.size() == 1 ? numbers.getFirst() : numbers.stream().flatMap(List::stream).toList(), i);
    }

    /** The 1 of "Quốc lộ 1" is no word of the address: "Minh Phát 1" is the first branch. */
    boolean has(String word) {
        return number.contains(word) || !NUMBER.matcher(word).matches() && name.has(word);
    }

    boolean isIn(PlaceName words) {
        return words.hasOneOf(List.of(name)) || words.hasOneOf(written);
    }

    /**
     * This street in a name.
     *
     * @param end the position after its last word
     * @param isHouse whether the whole number is there too: "285" is not the house of "285/7"
     */
    record Found(int end, boolean isHouse) {
    }

    /** Whether a name has this house. */
    boolean isHouseIn(PlaceName words) {
        return !number.isEmpty() && IntStream.range(0, words.size()).mapToObj(i -> streetAt(words, i))
                .anyMatch(found -> found != null && found.isHouse());
    }

    /** Null when neither it nor its part of the address starts there. */
    Found findAt(PlaceName words, int i) {
        Found street = streetAt(words, i);
        return street != null ? street : written.stream().filter(part -> words.hasAt(i, part)).findFirst()
                .map(part -> new Found(i + part.size(), false)).orElse(null);
    }

    /** Null when it does not start there. */
    Found streetAt(PlaceName words, int i) {
        House house = houseAt(words, i);
        int known = house.number.size();
        if (known > number.size() || !number.subList(0, known).equals(house.number)) {
            return null;
        }
        int start = known > 0 ? afterKind(words, house) : afterKind(words, i);
        // Without accents, "12 Duong Ba Trac" looks like "Đường Bá Trạc". But the "Cổng" of "Cổng Trần Phú" is a gate.
        boolean isKindInName = !name.hasAccents(0, name.size())
                && KINDS.getOrDefault(words.wordOrEmpty(start), List.of()).size() == 1 && words.hasAt(start + 1, name);
        start += isKindInName ? 1 : 0;
        // One word can be anything: "Huế" is a street too. At the end of a name it is one: "Phở Hòa Pasteur". But "Số 2"
        // is a branch.
        boolean isClear = name.size() > 1 || known > 0 || startsAt(words, i)
                || i > 0 && start + 1 == words.size() && !isNumber(words, start);
        int end = !isClear ? 0 : words.hasAt(start, name) ? start + name.size() : afterInitials(words, start);
        return end > 0 ? new Found(end, known > 0 && known == number.size()) : null;
    }

    /** "NTMK" is "Nguyễn Thị Minh Khai". */
    private int afterInitials(PlaceName words, int start) {
        return name.size() == 1 && name.isInitials(0) ? words.afterInitials(name.word(0), start) : 0;
    }

    /** A hamlet, a quarter or a residential area. */
    static boolean isArea(PlaceName words) {
        return AREA.matcher(words.toString()).matches();
    }

    /** Where the name of a street starts, behind its kind and the number of a house. */
    static int nameAt(PlaceName words, int i) {
        return isNumber(words, afterNumberWord(words, i))
                ? afterKind(words, houseAt(words, i)) : i + lengthOfKind(words, i);
    }

    /** Behind a number it is a street: "35 P. Tràng Tiền" is "35 Phố Tràng Tiền". */
    private static int afterKind(PlaceName words, House house) {
        int start = afterKind(words, house.end);
        return !house.number.isEmpty() && start + 1 < words.size() && UNITS.contains(words.accentedWord(start))
                ? start + 1 : start;
    }

    /** VietMap also has "Đường Công Trường Công Xã Paris". */
    private static int afterKind(PlaceName words, int i) {
        int start = i;
        for (int length = lengthOfKind(words, start); length > 0; length = lengthOfKind(words, start)) {
            start += length;
        }
        return afterNumberWord(words, start);
    }

    /** "Số 12" and "Đường số 5" are often written without the word. */
    private static int afterNumberWord(PlaceName name, int i) {
        return name.wordOrEmpty(i).equals(NUMBER_WORD) && isNumber(name, i + 1) ? i + 1 : i;
    }

    private static boolean isNumber(PlaceName name, int i) {
        String word = name.wordOrEmpty(i);
        // A comparison asks this for most words, and the pattern takes longer.
        return word.chars().limit(3).anyMatch(Character::isDigit) && NUMBER.matcher(word).matches();
    }

    /** The 3 of "285 3 Tháng 2" belongs to the street, the 12 of "12 Thăng Long" does not. */
    private static boolean isDay(PlaceName name, int i) {
        return name.wordOrEmpty(i + 1).equals(MONTH) && isNumber(name, i + 2);
    }

    /** How many words at this place are a kind of street, which one source writes and the other leaves out. */
    static int lengthOfKind(PlaceName name, int i) {
        if (i + 1 >= name.size()) {
            return 0;
        }
        List<AccentedWord> kind = KINDS.getOrDefault(name.word(i), List.of());
        return IntStream.range(0, kind.size()).allMatch(k -> isWord(name, i + k, kind.get(k))) ? kind.size() : 0;
    }

    /** "Dương" is a name, "Phở" a dish and "Cổng Trường" the gate of a school. */
    private static boolean isWord(PlaceName name, int i, AccentedWord word) {
        return name.accentedWord(i).equals(word) || !name.hasAccents(i, i + 1) && name.word(i).equals(word.plain());
    }

    static boolean startsAt(PlaceName name, int i) {
        return lengthOfKind(name, i) > 0 || ROADS.stream().anyMatch(words -> name.hasAt(i, words));
    }
}
