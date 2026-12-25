package com.geosearch.search.service;

import com.geosearch.common.util.TextNormalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The name and the address of a place in the parts that are compared with the other source.
 *
 * @param leftOut what the list has besides this name
 * @param searchWords of its name, as the search has them
 * @param streets the parts of its address, none for VietMap, which writes the street into the name
 */
record ReadPlace(PlaceName name, LeftOut leftOut, List<String> searchWords, List<Street> streets,
        NameComparison.Units units) {

    enum LeftOut {
        NOTHING,
        /** "Hoa Mai (tầng 2)" */
        REMARK,
        /** "SG001 - Hoa Mai" */
        CODE
    }

    private static final Pattern REMARK = Pattern.compile("\\([^()]*\\)");
    private static final Pattern CODE =
            Pattern.compile("(?U)^\\s*\\p{L}{1,6}[-_]?\\p{L}{0,3}\\d{2,}\\s*[-–:]?\\s+(?=\\p{L})");
    private static final Pattern DASH = Pattern.compile("\\s+[-–]\\s+");

    /** One for each way to read the name. VietMap writes "Khoa Nhi Bệnh Viện Hoa Mai" for "BV Hoa Mai - Khoa Nhi". */
    static List<ReadPlace> ofDataset(String name, List<Street> address, NameComparison.Units units) {
        List<ReadPlace> all = new ArrayList<>();
        all.add(ofDataset(name, LeftOut.NOTHING, address, units));
        String shortName = REMARK.matcher(name).replaceAll(" ").strip();
        LeftOut leftOut = shortName.equals(name.strip()) ? LeftOut.NOTHING : LeftOut.REMARK;
        if (leftOut == LeftOut.REMARK) {
            all.add(ofDataset(shortName, leftOut, address, units));
        }
        String[] parts = DASH.split(shortName);
        if (parts.length == 2) {
            all.add(ofDataset(parts[1] + " " + parts[0], leftOut, address, units));
        }
        Matcher code = CODE.matcher(shortName);
        if (code.find()) {
            all.add(ofDataset(shortName.substring(code.end()), LeftOut.CODE, address, units));
        }
        return List.copyOf(all);
    }

    private static ReadPlace ofDataset(
            String name, LeftOut leftOut, List<Street> address, NameComparison.Units units) {
        PlaceName read = PlaceName.of(name);
        // A part can be only a kind of street, "Đại lộ", or the name of the place.
        List<Street> streets = address.stream()
                .filter(street -> street.name().size() > 0 && !read.isJust(street.name())).toList();
        return new ReadPlace(read, leftOut, TextNormalizer.searchWords(name), streets, units);
    }

    static ReadPlace ofVietmap(String name, NameComparison.Units units) {
        return new ReadPlace(PlaceName.of(name), LeftOut.NOTHING, List.of(), List.of(), units);
    }
}
