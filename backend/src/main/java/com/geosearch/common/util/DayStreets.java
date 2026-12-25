package com.geosearch.common.util;

import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

/**
 * Streets that are named after a day and are written in many ways: "3/2" and "Ba Tháng Hai" are "3 Tháng 2", "CMT8" and
 * "Cách Mạng Tháng Tám" are "Cách Mạng Tháng 8".
 */
public final class DayStreets {

    /** Known ones, for when nothing else says that it is a street. */
    private static final Set<String> DAYS = Set.of("3/2", "8/3", "26/3", "29/3", "2/4", "16/4", "30/4", "1/5", "19/5",
            "27/7", "19/8", "21/8", "2/9", "23/9", "10/10", "23/10", "20/11", "22/12");
    private static final Map<String, String> MONTHS =
            Map.of("hai", "2", "ba", "3", "tu", "4", "nam", "5", "bay", "7", "tam", "8", "chin", "9");

    private static final String DAY = "(?<![\\p{L}\\p{N}/-])(?<!\\p{N}[.])"
            + "(?<day>\\d{1,2}[/-]\\d{1,2})(?![\\p{L}\\p{N}/-])";
    // Each pattern first looks at one letter, because most positions of a text can be left out by it.
    private static final Pattern CERTAIN = Pattern.compile("(?iu)(?=[\\dcb])(?:(?<=(?:đường|duong|phố|đ)[. ] ?)" + DAY
            + "|(?<![\\p{L}\\p{N}])(?:(?<august>cmt ?(?:8|tám|tam))"
            + "|(?<before>(?:ba|\\d{1,2}|c[aá]ch m[aạ]ng) th[aá]ng )"
            + "(?<month>hai|ba|t[uư]|n[aă]m|b[aả]y|t[aá]m|ch[ií]n))(?![\\p{L}\\p{N}]))");
    /** Only before the end of a name or a unit: in "3/2 Trần Phú" and "Hẻm 3/2" it is the number of a house. */
    private static final Pattern POSSIBLE = Pattern.compile("(?iu)(?=\\d)(?<!(?:số|nhà|hẻm|ngõ|ngách|kiệt) ?)" + DAY
            + "(?= ?(?:$|[^\\p{L}\\p{N}/ -]|- |(?:phuong|quan|p|q) ?\\p{N}|[hx][.]"
            + "|(?:p|q|tp|tx|tt|phường|quận|huyện|xã|thành phố|thị xã|thị trấn)(?![\\p{L}\\p{N}])))");
    private static final Pattern IN_FULL =
            Pattern.compile("(?iu)(?<!\\p{N})(\\d{1,2}) th[aá]ng (\\d{1,2})(?!\\p{N})");
    private static final Pattern LEADING_ZERO = Pattern.compile("(?<!\\p{N})0(?=\\p{N})");

    private DayStreets() {
    }

    /** Writes out what can only be such a street. "3/2" alone stays, because it can also be a house. */
    public static String writeOut(String text) {
        return CERTAIN.matcher(text).replaceAll(DayStreets::name);
    }

    /** Writes out a day in short form too, where it can be a street. */
    public static String writeOutAll(String text) {
        return POSSIBLE.matcher(writeOut(TextNormalizer.normalize(text))).replaceAll(DayStreets::day);
    }

    /** The other way to write such a street, the same text without one. */
    static String otherForm(String text) {
        String inFull = writeOutAll(text);
        return inFull.equals(text) ? IN_FULL.matcher(text).replaceAll("$1/$2") : inFull;
    }

    private static String name(MatchResult found) {
        if (found.group("august") != null) {
            return "cách mạng tháng 8";
        }
        if (found.group("month") != null) {
            String before = found.group("before");
            String month = TextNormalizer.removeAccents(found.group("month")).toLowerCase(Locale.ROOT);
            return (before.toLowerCase(Locale.ROOT).startsWith("ba ") ? "3" + before.substring(2) : before)
                    + MONTHS.get(month);
        }
        String[] day = shortDay(found).split("/");
        // While "30/04" is typed, it is "30/0" for a moment.
        return isUpTo(31, day[0]) && isUpTo(12, day[1])
                ? day[0] + " tháng " + day[1] : found.group("day");
    }

    private static boolean isUpTo(int last, String number) {
        int value = Integer.parseInt(number);
        return value > 0 && value <= last;
    }

    private static String day(MatchResult found) {
        String day = shortDay(found);
        return DAYS.contains(day) ? day.replace("/", " tháng ") : found.group("day");
    }

    private static String shortDay(MatchResult found) {
        return LEADING_ZERO.matcher(found.group("day")).replaceAll("").replace('-', '/');
    }
}
