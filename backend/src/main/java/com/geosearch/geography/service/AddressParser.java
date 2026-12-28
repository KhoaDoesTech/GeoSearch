package com.geosearch.geography.service;

import com.geosearch.common.util.TextNormalizer;
import com.geosearch.geography.model.Boundary;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Finds the units that the end of an address names, however they are written: with or without accents, with
 * abbreviations like "P.4" or "Q5", with dashes or a postal code. What could be two units is left out, not guessed.
 */
final class AddressParser {

    private static final Map<String, String> PREFIXES = Map.ofEntries(
            Map.entry("thanh pho", "thành phố"), Map.entry("tp", "thành phố"), Map.entry("t p", "thành phố"),
            Map.entry("tinh", "tỉnh"), Map.entry("t", "tỉnh"),
            Map.entry("quan", "quận"), Map.entry("q", "quận"),
            Map.entry("huyen", "huyện"), Map.entry("h", "huyện"),
            Map.entry("thi xa", "thị xã"), Map.entry("tx", "thị xã"), Map.entry("t x", "thị xã"),
            Map.entry("thi tran", "thị trấn"), Map.entry("tt", "thị trấn"), Map.entry("t t", "thị trấn"),
            Map.entry("phuong", "phường"), Map.entry("p", "phường"), Map.entry("f", "phường"),
            Map.entry("xa", "xã"), Map.entry("x", "xã"),
            Map.entry("dac khu", "đặc khu"));
    /** Kinds of districts that no province has. */
    private static final Set<String> DISTRICTS = Set.of("quận", "huyện", "thị xã");

    /** A unit can become another kind of the same level. */
    private static final List<Set<String>> LEVELS =
            List.of(Set.of("xã", "phường"), Set.of("quận", "huyện", "thị xã", "thành phố"));

    private static final Pattern PARTS = Pattern.compile("[,;]");
    /** Some addresses use dashes instead of commas. Only tried when commas do not work: "Bà Rịa - Vũng Tàu". */
    private static final Pattern PARTS_OR_DASHES = Pattern.compile("[,;]|\\s+[-–]\\s+");
    /** "12 Lê Lợi P.4 Q5 TPHCM" */
    private static final Pattern PARTS_OR_UNITS = Pattern.compile("(?iu)[,;]|\\s+(?=[pqf][. ]?\\d{1,2}(?!\\p{N})|(?:p|q|h|x|tp|tx|tt)[.]"
            + "|(?:tp ?|(?<!(?:tp|phố|pho) ))hcm(?!\\p{L})|(?:phường|phuong|quận|quan|huyện|huyen|thành phố|thanh pho|thị xã|thi xa|thị trấn|thi tran) "
            + "|(?<!(?:thị|thi|công|cong) )(?:xã|xa|tỉnh|tinh) (?!l[oộ] )\\p{L})");
    /** "Số 12, đường Lê Lợi" and "ngõ 12, Láng Hạ" */
    private static final Pattern COMMA_AFTER_HOUSE_NUMBER =
            Pattern.compile("(?iu)(?<=^|[,;] ?)((?:s[ốo] (?:nh[àa] )?|h[ẻe]m |ng[õo] |ng[áa]ch |ki[ệe]t )?\\d+\\p{L}?(?:[/-]\\d+\\p{L}?)*+) ?,");
    /** A place at a corner has two streets. */
    private static final Pattern PARTS_OF_STREET = Pattern.compile("(?iu)" + PARTS_OR_DASHES
            + "|\\s+v[àa]\\s+|\\s+(?=(?:kcn|kdc|kđt|khu (?:công nghiệp|dân cư|đô thị)) )");
    /** "45 Lý Tự Trọng (góc Thủ Khoa Huân)" and "Góc Nguyễn Du và Đồng Khởi" */
    private static final Pattern REMARK = Pattern.compile("(?iu)\\([^)]*\\)|(?<=^|[,;] ?)g[óo]c |\\s+g[óo]c\\s[^,;]*");
    /** "135 - 137 Nguyễn Huệ" is one house. */
    private static final Pattern DASH_IN_HOUSE_NUMBER = Pattern.compile("(?<=\\d)\\s+[-–]\\s+(?=\\d{1,4}\\b)");
    private static final Pattern POSTAL_CODE_AT_END = Pattern.compile("\\s+\\d{5,6}$");
    /** What can end an address after the province. */
    private static final Pattern COUNTRY_OR_POSTAL_CODE = Pattern.compile("(viet ?nam|vn|\\d{5,6})?");
    /** They start like a unit: "Xa lộ Hà Nội", "Tỉnh lộ 10" and "Xã Đàn". */
    private static final Pattern ROAD = Pattern.compile("(xa|tinh|huyen) lo |xa dan$");
    private static final Pattern LEADING_ZEROS = Pattern.compile("^0+(?=\\d)");
    /** "q5" and "p12" without a space. */
    private static final Pattern GLUED_NUMBER = Pattern.compile("^([pqf])(?=\\d+$)");

    private static final Map<String, String> OTHER_NAMES = Map.ofEntries(
            Map.entry("hcm", "tp ho chi minh"),
            Map.entry("tphcm", "tp ho chi minh"),
            Map.entry("tp hcm", "tp ho chi minh"),
            Map.entry("thanh pho hcm", "tp ho chi minh"),
            Map.entry("sai gon", "tp ho chi minh"),
            Map.entry("tp sai gon", "tp ho chi minh"),
            Map.entry("saigon", "tp ho chi minh"),
            Map.entry("sg", "tp ho chi minh"),
            Map.entry("ho chi minh city", "tp ho chi minh"),
            Map.entry("hcmc", "tp ho chi minh"),
            Map.entry("br vt", "ba ria vung tau"),
            Map.entry("hn", "tp ha noi"),
            Map.entry("tp hn", "tp ha noi"),
            Map.entry("thanh pho hn", "tp ha noi"),
            Map.entry("thua thien hue", "tp hue"),
            Map.entry("tinh thua thien hue", "tp hue"),
            // One city since 2021, but many addresses still have the districts.
            Map.entry("quan 2", "tp thu duc"),
            Map.entry("q 2", "tp thu duc"),
            Map.entry("quan 9", "tp thu duc"),
            Map.entry("q 9", "tp thu duc"),
            Map.entry("quan thu duc", "tp thu duc"),
            Map.entry("q thu duc", "tp thu duc"));

    Stream<AdminUnit> provincesAndDistricts(String foldedName) {
        return Stream.of(provinceNames, oldProvinceNames, districtNames)
                .flatMap(names -> names.getOrDefault(foldedName, List.of()).stream());
    }

    /** The unit that the end of an address names, and the text before it. */
    record Written(AdminUnit unit, String street) {
    }

    private final Map<String, List<AdminUnit>> provinceNames;
    private final Map<String, List<AdminUnit>> oldProvinceNames;
    private final Map<String, List<AdminUnit>> districtNames = new HashMap<>();

    /** @param provinceNames by folded name, the same for the provinces before the merger */
    AddressParser(Map<String, List<AdminUnit>> provinceNames, Map<String, List<AdminUnit>> oldProvinceNames) {
        this.provinceNames = withNamesInOneWord(provinceNames);
        this.oldProvinceNames = withNamesInOneWord(oldProvinceNames);
        oldProvinceNames.values().stream().flatMap(List::stream)
                .flatMap(province -> province.children().entrySet().stream())
                .forEach(named -> districtNames.computeIfAbsent(named.getKey(), name -> new ArrayList<>())
                        .addAll(named.getValue()));
    }

    /** "Danang" and "DakLak" */
    private static Map<String, List<AdminUnit>> withNamesInOneWord(Map<String, List<AdminUnit>> names) {
        Map<String, List<AdminUnit>> all = new HashMap<>(names);
        names.forEach((name, units) -> TextNormalizer.inOneWord(name).ifPresent(word -> all.putIfAbsent(word, units)));
        return all;
    }

    /** Reads the units from the end of an address, null when it ends neither with a province nor with a district. */
    Written readEnd(String text) {
        Written written = readEnd(text, PARTS);
        if (written == null) {
            written = readEnd(text, PARTS_OR_DASHES);
        }
        if (written == null || written.unit.boundary().type() != Boundary.WARD) {
            Written withoutCommas = readEnd(text, PARTS_OR_UNITS);
            boolean isMorePrecise = withoutCommas != null && (written == null
                    || withoutCommas.unit.boundary().type() > written.unit.boundary().type());
            written = isMorePrecise ? withoutCommas : written;
        }
        return written;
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
        // "Huyện Quảng Ninh" is not Tỉnh Quảng Ninh.
        if (named(districtNames, parts.getLast()).stream().anyMatch(named -> DISTRICTS.contains(named.getValue()))) {
            return readDistrict(parts);
        }
        AdminUnit province = province(provinceNames, part(parts, 1));
        AdminUnit oldProvince = province(oldProvinceNames, part(parts, 1));
        if (province == null && oldProvince == null) {
            return readDistrict(parts);
        }
        AdminUnit ward = province == null ? null : childOfKind(province.children(), part(parts, 2));
        AdminUnit district = oldProvince == null ? null : childOfKind(oldProvince.children(), part(parts, 2));
        AdminUnit oldWard = district == null ? null : ward(district, parts, 3);
        if (oldWard != null) {
            return written(oldWard, parts, 3);
        }
        // "P. Bến Nghé, TP.HCM" and "P. Phú Hội, TP. Huế, Thừa Thiên Huế" name no known district, but only one ward.
        if (oldProvince != null && district == null && namesItsKind(part(parts, 2))
                && (province == null || named(province.children(), part(parts, 2)).isEmpty())) {
            int fromEnd = namesItsKind(part(parts, 3)) ? 3 : 2;
            AdminUnit only = only(oldProvince.children().values().stream().flatMap(List::stream)
                    .map(one -> childOfKind(one.children(), part(parts, fromEnd))).filter(Objects::nonNull).toList());
            if (only != null) {
                return written(only, parts, fromEnd);
            }
        }
        // "Ba Đình, Hà Nội" can be the new ward or the old district around it, or a street.
        AdminUnit unit = district == null ? ward : ward == null || !canBeStreet(parts, 2) ? district : null;
        return unit == null ? written(province == null ? oldProvince : province, parts, 1) : written(unit, parts, 2);
    }

    /** Many addresses end with "Quận 1" and leave out the city. Only a district that no other province has is certain. */
    private Written readDistrict(List<String> parts) {
        AdminUnit district = childOfKind(districtNames, part(parts, 1));
        // "45 Trần Phú, Nha Trang" is in that city, but "Ba Đình" can be a street too, and "Điện Biên Phủ" mostly is one.
        if (district == null
                || !namesItsKind(part(parts, 1)) && (!district.boundary().prefix().equals("Thành phố")
                        || district.boundary().name().equals("Điện Biên Phủ"))) {
            return null;
        }
        AdminUnit ward = ward(district, parts, 2);
        return ward == null ? written(district, parts, 1) : written(ward, parts, 2);
    }

    private static AdminUnit ward(AdminUnit district, List<String> parts, int fromEnd) {
        return canBeStreet(parts, fromEnd) ? null : childOfKind(district.children(), part(parts, fromEnd));
    }

    /** The first part can be one, as in "Nguyễn Cư Trinh, Quận 1" and "115, Nguyễn Cư Trinh, Quận 1". */
    private static boolean canBeStreet(List<String> parts, int fromEnd) {
        return !namesItsKind(part(parts, fromEnd)) && (fromEnd >= parts.size()
                || COMMA_AFTER_HOUSE_NUMBER.matcher(part(parts, fromEnd + 1) + ",").matches());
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
        if (OTHER_NAMES.containsKey(text)) {
            return true;
        }
        String accented = withAccents(part);
        boolean hasAccents = hasAccents(part);
        // "Huyền Trân Công Chúa" is no "huyện".
        return PREFIXES.entrySet().stream().anyMatch(prefix -> text.startsWith(prefix.getKey() + " ")
                && (!hasAccents || !prefix.getKey().equals(fold(prefix.getValue()))
                        || accented.startsWith(withAccents(prefix.getValue()) + " ")));
    }

    /** The only province with this name. Accents do not matter here: "Đăk Lăk" is Đắk Lắk. */
    private static AdminUnit province(Map<String, List<AdminUnit>> names, String part) {
        return only(named(names, part).stream().map(Map.Entry::getKey).toList());
    }

    /**
     * The only district or ward with this name. "Phường 5" is not "Quận 5", and with accents "Thuận Hòa" is not
     * "Thuận Hóa".
     */
    private static AdminUnit childOfKind(Map<String, List<AdminUnit>> children, String part) {
        // As it is written, and with the short forms written out: "Quận HBT".
        List<String> written = List.of(withAccents(part), joined(TextNormalizer.accentedSearchWords(part)));
        boolean hasAccents = !OTHER_NAMES.containsKey(fold(part)) && hasAccents(part);
        List<Map.Entry<AdminUnit, String>> units = named(children, part).stream()
                .filter(named -> !hasAccents || written.stream()
                        .anyMatch(text -> text.endsWith(withAccents(named.getKey().boundary().name()))))
                .toList();
        List<AdminUnit> ofKind = units.stream().filter(named -> named.getValue().isEmpty() || isKind(named))
                .map(Map.Entry::getKey).toList();
        return only(!ofKind.isEmpty() ? ofKind
                : units.stream().filter(AddressParser::isUpgraded).map(Map.Entry::getKey).toList());
    }

    private static AdminUnit only(List<AdminUnit> units) {
        return units.size() == 1 ? units.getFirst() : null;
    }

    private static boolean isKind(Map.Entry<AdminUnit, String> named) {
        return named.getValue().equalsIgnoreCase(named.getKey().boundary().prefix());
    }

    /** "Xã Trảng Bom" is Phường Trảng Bom now. Only used when no unit is of the written kind. */
    private static boolean isUpgraded(Map.Entry<AdminUnit, String> named) {
        String kind = named.getKey().boundary().prefix().toLowerCase(Locale.ROOT);
        return LEVELS.stream().anyMatch(kinds -> kinds.contains(named.getValue()) && kinds.contains(kind));
    }

    /** Every unit with this name, with the kind that the text says it is, which is empty when it does not say one. */
    private static List<Map.Entry<AdminUnit, String>> named(Map<String, List<AdminUnit>> units, String part) {
        String folded = fold(part);
        List<Map.Entry<AdminUnit, String>> found = withName(units, OTHER_NAMES.getOrDefault(folded, folded));
        // By the short forms of the customer: "HP" with "hp => hải phòng".
        return found.isEmpty() ? withName(units, String.join(" ", TextNormalizer.searchWords(part))) : found;
    }

    private static List<Map.Entry<AdminUnit, String>> withName(Map<String, List<AdminUnit>> units, String text) {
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

    private static boolean hasAccents(String text) {
        return TextNormalizer.accentedWords(text).stream().anyMatch(TextNormalizer.AccentedWord::hasAccents);
    }

    /** Lower case, with the tone of each word at its end, because "Hòa" and "Hoà" are the same. */
    private static String withAccents(String text) {
        return joined(TextNormalizer.accentedWords(text));
    }

    private static String joined(List<TextNormalizer.AccentedWord> words) {
        return words.stream()
                .map(word -> word.letters() + word.tones())
                .collect(Collectors.joining(" "));
    }

    /** The parts of an address before its units: [Tầng 1, 12 Lê Lợi] for "Tầng 1, 12 Lê Lợi, P.4, Q5". */
    static List<String> partsBeforeUnits(String address) {
        String text = REMARK.matcher(TextNormalizer.normalize(address)).replaceAll("");
        text = DASH_IN_HOUSE_NUMBER.matcher(text).replaceAll("-");
        return PARTS_OF_STREET.splitAsStream(COMMA_AFTER_HOUSE_NUMBER.matcher(text).replaceAll("$1 "))
                .map(String::strip)
                .filter(part -> !COUNTRY_OR_POSTAL_CODE.matcher(fold(part)).matches())
                .filter(part -> !namesItsKind(part) || ROAD.matcher(fold(part)).lookingAt())
                .toList();
    }

    /** Without accents and dots, and with a space in "Q5" and "P.12". */
    static String fold(String text) {
        return GLUED_NUMBER.matcher(String.join(" ", TextNormalizer.words(text.replace('.', ' ')))).replaceFirst("$1 ");
    }
}
