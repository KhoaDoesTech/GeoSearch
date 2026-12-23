package com.geosearch.geography.service;

import com.geosearch.common.util.TextNormalizer;
import com.geosearch.common.util.TextNormalizer.AccentedWord;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Finds the units that the end of an address names, however they are written: with or without accents, with
 * abbreviations like "P.4" or "Q5", with dashes or a postal code. What could be two units is left out, not guessed.
 */
final class AddressParser {

    /** How a kind of unit can be written, without accents. */
    private static final Map<String, String> PREFIXES = Map.ofEntries(
            Map.entry("thanh pho", "thanh pho"), Map.entry("tp", "thanh pho"), Map.entry("t p", "thanh pho"),
            Map.entry("tinh", "tinh"),
            Map.entry("quan", "quan"), Map.entry("q", "quan"),
            Map.entry("huyen", "huyen"), Map.entry("h", "huyen"),
            Map.entry("thi xa", "thi xa"), Map.entry("tx", "thi xa"), Map.entry("t x", "thi xa"),
            Map.entry("thi tran", "thi tran"), Map.entry("tt", "thi tran"), Map.entry("t t", "thi tran"),
            Map.entry("phuong", "phuong"), Map.entry("p", "phuong"),
            Map.entry("xa", "xa"), Map.entry("x", "xa"),
            Map.entry("dac khu", "dac khu"));

    private static final Pattern NOT_LETTERS = Pattern.compile("[^\\p{L}\\p{M}\\p{N}]+");
    private static final Pattern PARTS = Pattern.compile("[,;]");
    /** Some addresses use dashes instead of commas. Only tried when commas do not work: "Bà Rịa - Vũng Tàu". */
    private static final Pattern PARTS_OR_DASHES = Pattern.compile("[,;]|\\s+[-–]\\s+");
    private static final Pattern POSTAL_CODE_AT_END = Pattern.compile("\\s+\\d{5,6}$");
    /** What can end an address after the province. */
    private static final Pattern COUNTRY_OR_POSTAL_CODE = Pattern.compile("(viet ?nam|vn|\\d{5,6})?");
    private static final Pattern LEADING_ZEROS = Pattern.compile("^0+(?=\\d)");
    /** "q5" and "p12" without a space. */
    private static final Pattern GLUED_NUMBER = Pattern.compile("^([pq])(?=\\d+$)");

    private static final Map<String, String> OTHER_NAMES = Map.ofEntries(
            Map.entry("hcm", "tp ho chi minh"),
            Map.entry("tphcm", "tp ho chi minh"),
            Map.entry("tp hcm", "tp ho chi minh"),
            Map.entry("thanh pho hcm", "tp ho chi minh"),
            Map.entry("sai gon", "tp ho chi minh"),
            Map.entry("tp sai gon", "tp ho chi minh"),
            Map.entry("hn", "tp ha noi"),
            Map.entry("tp hn", "tp ha noi"),
            Map.entry("thanh pho hn", "tp ha noi"),
            Map.entry("thua thien hue", "tp hue"),
            Map.entry("tinh thua thien hue", "tp hue"));

    /** The unit that the end of an address names, and the text before it. */
    record Written(AdminUnit unit, String street) {
    }

    private final Map<String, List<AdminUnit>> provinceNames;
    private final Map<String, List<AdminUnit>> oldProvinceNames;

    /** @param provinceNames by folded name, the same for the provinces before the merger */
    AddressParser(Map<String, List<AdminUnit>> provinceNames, Map<String, List<AdminUnit>> oldProvinceNames) {
        this.provinceNames = provinceNames;
        this.oldProvinceNames = oldProvinceNames;
    }

    /** Reads the units from the end of an address, null when it does not end with a province. */
    Written readEnd(String text) {
        Written written = readEnd(text, PARTS);
        return written == null && (text.indexOf('-') >= 0 || text.indexOf('–') >= 0)
                ? readEnd(text, PARTS_OR_DASHES)
                : written;
    }

    private Written readEnd(String text, Pattern separators) {
        List<String> parts = new ArrayList<>(
                Arrays.stream(separators.split(text)).map(String::strip).filter(part -> !part.isEmpty()).toList());
        while (!parts.isEmpty() && COUNTRY_OR_POSTAL_CODE.matcher(fold(parts.getLast())).matches()) {
            parts.removeLast();
        }
        // "TP.HCM 700000"
        if (!parts.isEmpty()) {
            parts.set(parts.size() - 1, POSTAL_CODE_AT_END.matcher(parts.getLast()).replaceFirst(""));
        }
        // "Điện Biên" alone is as likely the name of a street.
        if (parts.isEmpty() || parts.size() == 1 && !namesItsKind(parts.getFirst())) {
            return null;
        }
        AdminUnit province = child(provinceNames, part(parts, 1));
        AdminUnit oldProvince = child(oldProvinceNames, part(parts, 1));
        AdminUnit ward = province == null ? null : childOfKind(province.children(), part(parts, 2));
        AdminUnit district = oldProvince == null ? null : childOfKind(oldProvince.children(), part(parts, 2));
        AdminUnit oldWard = district == null ? null : childOfKind(district.children(), part(parts, 3));
        if (oldWard != null) {
            return written(oldWard, parts, 3);
        }
        // "Ba Đình, Hà Nội" can be the old district or the new ward.
        if ((ward == null) != (district == null)) {
            return written(ward == null ? district : ward, parts, 2);
        }
        AdminUnit known = province == null ? oldProvince : province;
        return known == null ? null : written(known, parts, 1);
    }

    private static Written written(AdminUnit unit, List<String> parts, int used) {
        return new Written(unit, String.join(", ", parts.subList(0, parts.size() - used)));
    }

    /** Counted from the end, empty when there are fewer. */
    private static String part(List<String> parts, int fromEnd) {
        return parts.size() < fromEnd ? "" : parts.get(parts.size() - fromEnd);
    }

    private static boolean namesItsKind(String part) {
        String text = fold(part);
        return OTHER_NAMES.containsKey(text)
                || PREFIXES.keySet().stream().anyMatch(prefix -> text.startsWith(prefix + " "));
    }

    /** The only province with this name. Accents do not matter here: "Đăk Lăk" is Đắk Lắk. */
    private static AdminUnit child(Map<String, List<AdminUnit>> provinces, String part) {
        List<AdminUnit> units = named(provinces, part).stream().map(Map.Entry::getKey).distinct().toList();
        return units.size() == 1 ? units.getFirst() : null;
    }

    /**
     * The only district or ward with this name. "Phường 5" is not "Quận 5", and with accents "Thuận Hòa" is not
     * "Thuận Hóa".
     */
    private static AdminUnit childOfKind(Map<String, List<AdminUnit>> children, String part) {
        String accented = withAccents(part);
        boolean hasAccents = !accented.equals(String.join(" ", TextNormalizer.words(part)));
        List<AdminUnit> units = named(children, part).stream()
                .filter(named -> named.getValue().isEmpty()
                        || named.getValue().equals(fold(named.getKey().boundary().prefix())))
                .map(Map.Entry::getKey)
                .filter(unit -> !hasAccents || accented.endsWith(withAccents(unit.boundary().name())))
                .distinct()
                .toList();
        return units.size() == 1 ? units.getFirst() : null;
    }

    /** Every unit with this name, with the kind that the text says it is, which is empty when it does not say one. */
    private static List<Map.Entry<AdminUnit, String>> named(Map<String, List<AdminUnit>> units, String part) {
        String folded = fold(part);
        String text = OTHER_NAMES.getOrDefault(folded, folded);
        List<Map.Entry<AdminUnit, String>> found = new ArrayList<>();
        units.getOrDefault(text, List.of()).forEach(unit -> found.add(Map.entry(unit, "")));
        PREFIXES.forEach((prefix, kind) -> {
            if (text.startsWith(prefix + " ")) {
                String name = LEADING_ZEROS.matcher(text.substring(prefix.length() + 1)).replaceFirst("");
                units.getOrDefault(name, List.of()).forEach(unit -> found.add(Map.entry(unit, kind)));
            }
        });
        return found;
    }

    /** Lower case, with the tone of each word at its end, because "Hòa" and "Hoà" are the same. */
    private static String withAccents(String text) {
        String decomposed = Normalizer.normalize(text, Normalizer.Form.NFD).toLowerCase(Locale.ROOT);
        return Arrays.stream(NOT_LETTERS.split(decomposed))
                .filter(word -> !word.isEmpty())
                .map(AccentedWord::of)
                .map(word -> word.letters() + word.tones())
                .collect(Collectors.joining(" "));
    }

    /**
     * The parts of an address between its commas, written one way, so that "P.04, Q5, TP.HCM" and "Phường 4, Quận 5,
     * Thành phố Hồ Chí Minh" are equal. The country and postal codes are left out.
     */
    static List<String> comparableParts(String address) {
        return Arrays.stream(PARTS_OR_DASHES.split(address))
                .map(AddressParser::fold)
                .filter(part -> !part.isEmpty() && !COUNTRY_OR_POSTAL_CODE.matcher(part).matches())
                .map(AddressParser::comparable)
                .toList();
    }

    private static String comparable(String part) {
        String text = OTHER_NAMES.getOrDefault(part, part);
        for (Map.Entry<String, String> prefix : PREFIXES.entrySet()) {
            if (text.startsWith(prefix.getKey() + " ")) {
                String name = text.substring(prefix.getKey().length() + 1);
                return prefix.getValue() + " " + LEADING_ZEROS.matcher(name).replaceFirst("");
            }
        }
        return text;
    }

    /** Without accents and dots, and with a space in "Q5" and "P.12". */
    static String fold(String text) {
        return GLUED_NUMBER.matcher(String.join(" ", TextNormalizer.words(text.replace('.', ' ')))).replaceFirst("$1 ");
    }
}
