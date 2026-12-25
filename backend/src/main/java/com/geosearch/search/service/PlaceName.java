package com.geosearch.search.service;

import com.geosearch.common.util.DayStreets;
import com.geosearch.common.util.TextNormalizer;
import com.geosearch.common.util.TextNormalizer.AccentedWord;
import com.geosearch.search.model.BusinessKind;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * The words of a name, written one way, to find parts of one name in another. A missing accent says nothing, but
 * "Thủy" is not "Thúy".
 */
final class PlaceName {

    /** The same kind in other words. VietMap also has English names: "Tu Du Hospital" is "Bệnh Viện Từ Dũ". */
    private static final Map<List<String>, List<String>> KINDS = Map.ofEntries(
            kind("hospital", "benh vien"), kind("clinic", "phong kham"), kind("dental", "nha khoa"),
            kind("dental clinic", "nha khoa"), kind("pharmacy", "nha thuoc"),
            kind("hieu thuoc", "nha thuoc"), kind("quay thuoc", "nha thuoc"), kind("tiem thuoc", "nha thuoc"),
            kind("market", "cho"),
            kind("supermarket", "sieu thi"), kind("hotel", "khach san"), kind("restaurant", "nha hang"),
            kind("museum", "bao tang"), kind("airport", "san bay"),
            kind("cang hang khong", "san bay"), kind("bus station", "ben xe"), kind("ben xe buyt", "tram xe buyt"),
            kind("tram dung xe buyt", "tram xe buyt"),
            kind("center", "trung tam"), kind("tower", "toa nha"), kind("building", "toa nha"),
            kind("school", "truong"), kind("university", "dai hoc"), kind("truong dai hoc", "dai hoc"),
            kind("truong cao dang", "cao dang"), kind("truong trung cap", "trung cap"),
            kind("truong trung hoc", "trung hoc"), kind("truong trung hoc co so", "trung hoc co so"),
            kind("trung hoc co so", "trung hoc co so"), kind("truong trung hoc pho thong", "trung hoc pho thong"),
            kind("trung hoc pho thong", "trung hoc pho thong"),
            kind("truong tieu hoc", "tieu hoc"), kind("truong th", "tieu hoc"),
            kind("truong mam non", "mam non"), kind("truong mau giao", "mam non"), kind("mau giao", "mam non"),
            kind("tram xang", "cay xang"), kind("tram xang dau", "cay xang"), kind("cua hang xang dau", "cay xang"),
            kind("doanh nghiep tu nhan xang dau", "cay xang"), kind("bai tam", "bai bien"),
            kind("quan ca phe", "ca phe"), kind("kinh mat", "mat kinh"),
            kind("sua xe may", "sua xe"), kind("sua xe gan may", "sua xe"),
            kind("garage", "gara"), kind("garage o to", "gara"), kind("gara o to", "gara"),
            // "Moonlake Coffee" is "Cà Phê Moonlake".
            kind("ca phe", "ca phe"));
    /** Not the name of one place: "Khách sạn Đà Lạt" and "Khách Sạn Trần Phú" are two, also in Đà Lạt on that street. */
    private static final Set<List<String>> USUAL_KINDS = Stream.of(KINDS.values(), BusinessKind.names(),
                    Stream.of("trung cap nghe", "nha khach", "homestay", "villa", "resort", "spa",
                            "tram y te", "quan an", "quan nhau", "pho", "com tam", "com ga", "bun cha",
                            "bun bo", "bun dau", "mi quang", "banh mi", "hai san", "bia hoi", "karaoke", "bida",
                            "tiem vang", "giat ui", "rua xe", "tnhh", "buu dien", "buu cuc",
                            "uy ban nhan dan", "cong an", "chi cuc thue", "nha van hoa", "phong giao dich", "va", "and")
                            .map(kind -> List.of(kind.split(" "))).toList())
            .flatMap(Collection::stream).collect(Collectors.toUnmodifiableSet());
    private static final int LONGEST_KIND = 6;
    private static final List<String> OFFICE = List.of("co", "so");
    private static final List<List<String>> BRANCHES = List.of(OFFICE, List.of("cs"), List.of("chi", "nhanh"),
            List.of("cn"), List.of("phong", "giao", "dich"));

    /** "QL1A", "QL 1A" and "QL.1A" are "Quốc lộ 1A", "ĐT 10" is "Tỉnh lộ 10", "CS2" is "Cơ sở 2". */
    private static final Pattern NUMBERED = Pattern.compile(
            "(?iu)(?=[qthdđc])(?<![\\p{L}\\p{N}])(ql|tl|hl|[dđ]t|đường tỉnh|duong tinh|cs|cn)[. ]?(?=\\d)");
    /** One road with two usual numbers. */
    private static final Pattern NATIONAL_ROAD_1A = Pattern.compile("(?iu)(?<=quốc lộ |quoc lo )1a(?![\\p{L}\\p{N}])");
    /** "ZenMart+" is another shop than "ZenMart". */
    private static final Pattern PLUS = Pattern.compile("(?<=[\\p{L}\\p{N}])(\\+(?![\\p{L}\\p{N}])| \\+(?=$| (?:[Đđ]|[Pp]hố |\\d)))");
    /** "Tòa S1.02" and "Tháp T3", but not "Tòa án" */
    private static final Pattern BUILDING =
            Pattern.compile("(?iu)(?<![\\p{L}\\p{N}])(t[òo]a|toà|th[áa]p) (?=\\p{L}{0,3}\\d)");
    private static final int MOST_INITIALS = 5;
    private static final Pattern LEADING_ZEROS = Pattern.compile("(?<!\\p{L}|\\p{N}|\\p{N}[.])0+(?=\\p{N})");
    private static final Map<String, String> BEFORE_NUMBERS = Map.of("ql", "quốc lộ ", "tl", "tỉnh lộ ",
            "hl", "hương lộ ", "dt", "tỉnh lộ ", "duong tinh", "tỉnh lộ ", "cs", "cơ sở ", "cn", "chi nhánh ");
    /** VietMap lists one such place several times, at the streets around it. Of a shop it lists each branch once. */
    private static final List<PlaceName> LANDMARKS = Stream.of("chợ", "bệnh viện", "ga", "sân bay", "bến xe",
            "công viên", "nhà hát", "bảo tàng", "nhà thờ", "chùa", "sân vận động", "khu công nghiệp", "khu đô thị",
            "tòa nhà", "chung cư", "đại học", "cao đẳng", "trung học", "tiểu học", "mầm non")
            .map(PlaceName::of).toList();

    private final List<AccentedWord> accented;
    private final List<String> words;
    private final String joined;
    /** Where each word starts in the joined text, and where the last one ends. */
    private final int[] starts;
    private final int lengthOfKind;
    private final boolean[] accents;

    private PlaceName(List<AccentedWord> accented) {
        this(accented, accented.stream().map(AccentedWord::plain).toList());
    }

    private PlaceName(List<AccentedWord> accented, List<String> words) {
        this.accented = accented;
        this.words = words;
        this.joined = String.join("", words);
        this.lengthOfKind = lengthOfKind(words);
        this.starts = new int[words.size() + 1];
        this.accents = new boolean[words.size()];
        for (int i = 0; i < words.size(); i++) {
            starts[i + 1] = starts[i] + words.get(i).length();
            accents[i] = !accented.get(i).tones().isEmpty() || !accented.get(i).letters().equals(words.get(i));
        }
    }

    static PlaceName of(String text) {
        String written = NUMBERED.matcher(DayStreets.writeOutAll(PLUS.matcher(text).replaceAll(" plus ")))
                .replaceAll(word -> BEFORE_NUMBERS.get(plain(word.group(1))));
        written = BUILDING.matcher(written).replaceAll("tòa nhà ");
        written = NATIONAL_ROAD_1A.matcher(LEADING_ZEROS.matcher(written).replaceAll("")).replaceAll("1");
        return new PlaceName(withUsualKinds(
                TextNormalizer.accentedSearchWords(written).stream().map(AccentedWord::withI).toList()));
    }

    private static Map.Entry<List<String>, List<String>> kind(String kind, String vietnamese) {
        return Map.entry(List.of(kind.split(" ")), List.of(vietnamese.split(" ")));
    }

    private static String plain(String word) {
        return TextNormalizer.removeAccents(word).toLowerCase(Locale.ROOT);
    }

    /** The kind comes first in Vietnamese. */
    private static List<AccentedWord> withUsualKinds(List<AccentedWord> accented) {
        List<String> words = accented.stream().map(AccentedWord::plain).toList();
        List<AccentedWord> result = new ArrayList<>(accented.size());
        int kinds = 0;
        for (int i = 0; i < words.size(); ) {
            int length = longestAt(words, i, KINDS.keySet());
            if (length == 0) {
                result.add(accented.get(i));
                i++;
            } else {
                List<String> kind = KINDS.get(words.subList(i, i + length));
                result.addAll(kinds, kind.stream().map(AccentedWord::of).toList());
                kinds += kind.size();
                i += length;
            }
        }
        return result;
    }

    /** How many words from there on are one of these kinds. */
    private static int longestAt(List<String> words, int i, Set<List<String>> kinds) {
        int length = Math.min(LONGEST_KIND, words.size() - i);
        while (length > 0 && !kinds.contains(words.subList(i, i + length))) {
            length--;
        }
        return length;
    }

    private static int lengthOfKind(List<String> words) {
        int end = 0;
        for (int length = longestAt(words, 0, USUAL_KINDS); length > 0; length = longestAt(words, end, USUAL_KINDS)) {
            end += length;
        }
        return end;
    }

    boolean isLandmark() {
        // "Gà rán" is no "ga", and "Cho thuê xe" and "Z-Market" are no "chợ".
        return LANDMARKS.stream().anyMatch(
                kind -> hasAt(0, kind) && (kind.size() > 1 || hasAccents(0, 1) == kind.hasAccents(0, 1)));
    }

    /** How many words at the start only tell the kind of place. */
    int lengthOfKind() {
        return lengthOfKind;
    }

    /** A company comes right after the kind, and its name is seldom a Vietnamese word. */
    boolean hasCompanyAt(int i) {
        return i == lengthOfKind && i < size() && words.get(i).chars().allMatch(Character::isLetter)
                && !TextNormalizer.isSyllable(words.get(i));
    }

    /** "Thanh Tâm" is the name of many places, "Greenmed" of one or a chain. */
    boolean hasForeignWord() {
        return words.stream().anyMatch(word -> word.chars().allMatch(Character::isLetter) && !TextNormalizer.isSyllable(word));
    }

    /** The first words that do not only tell the kind of place. */
    PlaceName brand() {
        return brandAt(lengthOfKind);
    }

    /** One word is not enough to know a brand by: "Landmark 81" and "Landmark Holding" are two. */
    PlaceName brandAt(int i) {
        return wordsFrom(i, 2);
    }

    /** Fewer when the name ends before. */
    PlaceName wordsFrom(int from, int count) {
        return part(from, Math.min(from + count, size()));
    }

    int size() {
        return words.size();
    }

    List<String> words() {
        return words;
    }

    /** "Hoa Mai CS2" and "Hoa Mai - Cơ sở Trần Phú" */
    boolean isBranch() {
        return IntStream.range(1, size()).anyMatch(this::isBranchAt);
    }

    /** A "trung học cơ sở" is a kind of school. */
    boolean isBranchAt(int i) {
        return i >= lengthOfKind && BRANCHES.stream().anyMatch(kind -> hasAt(i, kind));
    }

    /** Such as the number of a house: "12", "K72". */
    boolean hasNumber() {
        return words.stream().anyMatch(word -> word.chars().anyMatch(Character::isDigit));
    }

    /** The word between the numbers of "30 tháng 4". */
    boolean isMonthAt(int i) {
        return i > 0 && i + 1 < size() && words.get(i).equals("thang")
                && Character.isDigit(words.get(i - 1).charAt(0)) && Character.isDigit(words.get(i + 1).charAt(0));
    }

    String word(int i) {
        return words.get(i);
    }

    String wordOrEmpty(int i) {
        return i < size() ? words.get(i) : "";
    }

    boolean has(String word) {
        return words.contains(word);
    }

    AccentedWord accentedWord(int i) {
        return accented.get(i);
    }

    PlaceName part(int from, int to) {
        return new PlaceName(accented.subList(from, to), words.subList(from, to));
    }

    @Override
    public String toString() {
        return String.join(" ", words);
    }

    boolean hasAccents(int from, int to) {
        for (int i = from; i < to; i++) {
            if (accents[i]) {
                return true;
            }
        }
        return false;
    }

    boolean hasAt(int from, List<String> other) {
        return from + other.size() <= size() && words.subList(from, from + other.size()).equals(other);
    }

    boolean hasAt(int from, PlaceName other) {
        return other.size() > 0 && hasAt(from, other, 0);
    }

    /** Whether the last words of the other name, from this position on, are there. */
    private boolean hasAt(int from, PlaceName other, int otherFrom) {
        int count = other.size() - otherFrom;
        if (from + count > size()) {
            return false;
        }
        for (int i = 0; i < count; i++) {
            if (!words.get(from + i).equals(other.words.get(otherFrom + i))
                    || !isSame(from + i, from + i + 1, other, otherFrom + i, otherFrom + i + 1)) {
                return false;
            }
        }
        return true;
    }

    /** Whether the last words of the other name, from this position on, are somewhere in this one. */
    boolean hasEndOf(PlaceName other, int otherFrom) {
        return IntStream.rangeClosed(0, size() - other.size() + otherFrom).anyMatch(i -> hasAt(i, other, otherFrom));
    }

    /** Whether some of the words behind the kind of place are in the other name too, however they are spaced. */
    boolean sharesWords(PlaceName other) {
        for (int i = lengthOfKind; i < size(); i++) {
            for (int j = 0; j < other.size(); j++) {
                if (joined.charAt(starts[i]) == other.joined.charAt(other.starts[j])
                        && (sameWords(i, other, j) != null || sameInitials(i, other, j) != null)) {
                    return true;
                }
            }
        }
        return false;
    }

    boolean isJust(PlaceName other) {
        return size() == other.size() && hasAt(0, other);
    }

    boolean hasOneOf(List<PlaceName> names) {
        return IntStream.range(0, size()).anyMatch(i -> names.stream().anyMatch(name -> hasAt(i, name)));
    }

    /** The positions after some words that are in both names. */
    record Ends(int end, int otherEnd) {
    }

    /**
     * The next word of both names, or the next few when they are only spaced differently: "Lo.op Mart" and "Loopmart".
     * Null when they are not the same there.
     */
    Ends sameWords(int from, PlaceName other, int otherFrom) {
        int end = from;
        int otherEnd = otherFrom;
        int length = 0;
        int otherLength = 0;
        do {
            if (length <= otherLength) {
                if (end == size()) {
                    return null;
                }
                length = starts[++end] - starts[from];
            } else {
                if (otherEnd == other.size()) {
                    return null;
                }
                otherLength = other.starts[++otherEnd] - other.starts[otherFrom];
            }
            if (!joined.regionMatches(starts[from], other.joined, other.starts[otherFrom], Math.min(length, otherLength))) {
                return null;
            }
        } while (length != otherLength);
        boolean canBeJoined = end == from + 1 && otherEnd == otherFrom + 1
                || !TextNormalizer.isSyllable(joined.substring(starts[from], starts[end]))
                && !hasSplitNumber(from, end) && !other.hasSplitNumber(otherFrom, otherEnd);
        return canBeJoined && isSame(from, end, other, otherFrom, otherEnd) ? new Ends(end, otherEnd) : null;
    }

    /** One has the initials of the other: "BHT" and "Bách Hóa Tím". Two letters can only be a kind: "NT" and "CS". */
    Ends sameInitials(int from, PlaceName other, int otherFrom) {
        if (from == size() || otherFrom == other.size()
                || words.get(from).charAt(0) != other.words.get(otherFrom).charAt(0)) {
            return null;
        }
        int otherEnd = isInitials(from) ? other.afterInitials(words.get(from), otherFrom) : 0;
        int end = otherEnd == 0 && other.isInitials(otherFrom) ? afterInitials(other.words.get(otherFrom), from) : 0;
        return otherEnd > 0 ? new Ends(from + 1, otherEnd) : end > 0 ? new Ends(end, otherFrom + 1) : null;
    }

    private static boolean isKind(List<String> words) {
        return USUAL_KINDS.contains(words) || words.equals(OFFICE);
    }

    boolean isInitials(int i) {
        String word = words.get(i);
        return word.length() > 1 && word.length() <= MOST_INITIALS
                && word.chars().allMatch(c -> c >= 'a' && c <= 'z' && "aeiouy".indexOf(c) < 0);
    }

    /** The position after the words with these initials, 0 when the words there have others. */
    int afterInitials(String initials, int from) {
        int end = from + initials.length();
        return end <= size() && IntStream.range(0, initials.length())
                .allMatch(i -> words.get(from + i).charAt(0) == initials.charAt(i))
                && (initials.length() > 2 || isKind(words.subList(from, end))) ? end : 0;
    }

    /** "12/3" is not "123". */
    private boolean hasSplitNumber(int from, int to) {
        return IntStream.range(from + 1, to).map(word -> starts[word])
                .anyMatch(at -> Character.isDigit(joined.charAt(at - 1)) && Character.isDigit(joined.charAt(at)));
    }

    private boolean isSame(int from, int to, PlaceName other, int otherFrom, int otherTo) {
        if (!hasAccents(from, to) || !other.hasAccents(otherFrom, otherTo)) {
            return true;
        }
        AccentedWord word = asOneWord(from, to);
        AccentedWord otherWord = other.asOneWord(otherFrom, otherTo);
        return word.matches(otherWord, false) || otherWord.matches(word, false);
    }

    private AccentedWord asOneWord(int from, int to) {
        if (to == from + 1) {
            return accented.get(from);
        }
        StringBuilder letters = new StringBuilder();
        StringBuilder tones = new StringBuilder();
        for (AccentedWord word : accented.subList(from, to)) {
            letters.append(word.letters());
            tones.append(word.tones());
        }
        return new AccentedWord(letters.toString(), tones.toString());
    }
}
