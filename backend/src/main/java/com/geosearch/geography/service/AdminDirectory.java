package com.geosearch.geography.service;

import com.geosearch.common.io.ExcelReader;
import com.geosearch.common.io.Table;
import com.geosearch.common.util.TextNormalizer;
import com.geosearch.geography.model.Address;
import com.geosearch.geography.model.AdminAreas;
import com.geosearch.geography.model.Agreement;
import com.geosearch.geography.model.Boundary;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.PropertyNamingStrategies.SnakeCaseStrategy;
import tools.jackson.databind.annotation.JsonNaming;
import tools.jackson.databind.json.JsonMapper;

/**
 * The administrative units of Vietnam before and after the merger of 2025, from the open data of VietMap. Finds the
 * units of an address without calling an API. What is not certain is left out instead of guessed.
 *
 * @see <a href="https://github.com/vietmap-company/vietnam_administrative_address">The data and its license</a>
 */
@Component
public class AdminDirectory {

    private static final String FOLDER = "vietnam-admin/";
    private static final int PROVINCE = Boundary.PROVINCE;
    private static final int DISTRICT = Boundary.DISTRICT;
    private static final int WARD = Boundary.WARD;
    private static final Pattern DIGITS = Pattern.compile("\\d{1,9}");

    private final Map<Integer, AdminUnit> provinces = new HashMap<>();
    private final Map<Integer, AdminUnit> wards = new HashMap<>();
    private final Map<Integer, AdminUnit> oldProvinces = new HashMap<>();
    private final Map<Integer, AdminUnit> oldDistricts = new HashMap<>();
    private final Map<Integer, AdminUnit> oldWards = new HashMap<>();
    private final AddressParser parser;

    @JsonNaming(SnakeCaseStrategy.class)
    private record Entry(String name, String nameWithType, String parentCode) {
    }

    public AdminDirectory() {
        Map<String, List<AdminUnit>> provinceNames = new HashMap<>();
        Map<String, List<AdminUnit>> oldProvinceNames = new HashMap<>();
        load("province.json", PROVINCE, false, null, provinces, provinceNames);
        load("ward.json", WARD, false, provinces, wards, null);
        load("province_old.json", PROVINCE, true, null, oldProvinces, oldProvinceNames);
        load("district_old.json", DISTRICT, true, oldProvinces, oldDistricts, null);
        load("ward_old.json", WARD, true, oldDistricts, oldWards, null);
        linkOldToNew();
        // Searches run at the same time and only read them.
        Stream.of(provinces, wards, oldProvinces, oldDistricts, oldWards)
                .forEach(units -> units.values().forEach(AdminUnit::areas));
        parser = new AddressParser(provinceNames, oldProvinceNames);
    }

    /** @param names where the units are found by name, null for the children of their parents */
    private static void load(String file, int type, boolean old, Map<Integer, AdminUnit> parents,
            Map<Integer, AdminUnit> units, Map<String, List<AdminUnit>> names) {
        Map<String, Entry> entries = JsonMapper.shared().readValue(read(file), new TypeReference<>() { });
        entries.forEach((code, entry) -> {
            AdminUnit parent = parents == null ? null : parents.get(Integer.valueOf(entry.parentCode()));
            String prefix = prefixOf(entry);
            String fullName = (prefix + " " + entry.name()).strip();
            int id = Integer.parseInt(code);
            AdminUnit unit = new AdminUnit(new Boundary(type, id, entry.name(), prefix, fullName), parent, old);
            units.put(id, unit);
            (parent == null ? names : parent.children())
                    .computeIfAbsent(AddressParser.fold(entry.name()), name -> new ArrayList<>()).add(unit);
        });
    }

    /** "Thành phố" of "Thành Phố Hà Nội", written the same way everywhere. */
    private static String prefixOf(Entry entry) {
        String withType = entry.nameWithType().strip();
        String prefix = withType.substring(0, withType.length() - entry.name().length()).strip();
        return prefix.isEmpty() ? "" : prefix.charAt(0) + prefix.substring(1).toLowerCase(Locale.ROOT);
    }

    private void linkOldToNew() {
        Table mapping;
        try {
            mapping = ExcelReader.readTrusted(resource("admin_mapping_old_to_new_10_25.xlsx"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        for (Table.Row row : mapping.rows()) {
            List<String> cells = row.cells();
            if (cells.size() > 8) {
                AdminUnit.link(oldProvinces.get(id(cells.get(0))), provinces.get(id(cells.get(6))));
                AdminUnit.link(oldWards.get(id(cells.get(4))), wards.get(id(cells.get(8))));
            }
        }
    }

    private static Integer id(String cell) {
        return DIGITS.matcher(cell).matches() ? Integer.valueOf(cell) : null;
    }

    private static byte[] read(String file) {
        try (InputStream in = resource(file).getInputStream()) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static ClassPathResource resource(String file) {
        return new ClassPathResource(FOLDER + file);
    }

    /** The street of an address and what comes before it, such as a floor or a building. */
    public static List<String> partsBeforeUnits(Address address) {
        return AddressParser.partsBeforeUnits(address.street());
    }

    /** The units with this name in these areas: "An Hòa" of "An Hòa, Ninh Kiều, Cần Thơ" can also be a street. */
    public List<AdminAreas> unitsNamed(String name, AdminAreas areas) {
        List<AdminUnit> known = Stream.of(smallest(areas.current(), provinces, Map.of(), wards),
                        smallest(areas.old(), oldProvinces, oldDistricts, oldWards))
                .filter(Objects::nonNull).toList();
        String unit = AddressParser.fold(name);
        Stream<AdminUnit> units = known.isEmpty() ? parser.provincesAndDistricts(unit)
                : known.stream().flatMap(parent -> Stream.concat(Stream.of(parent),
                                parent.children().values().stream().flatMap(List::stream)))
                        .flatMap(parent -> parent.children().getOrDefault(unit, List.of()).stream());
        return units.map(AdminUnit::areas).distinct().toList();
    }

    private static AdminUnit smallest(List<Boundary> units, Map<Integer, AdminUnit> provinces,
            Map<Integer, AdminUnit> districts, Map<Integer, AdminUnit> wards) {
        return units.isEmpty() ? null : List.of(provinces, districts, wards).get(units.getFirst().type())
                .get(units.getFirst().id());
    }

    /**
     * The units of an address, by the ids of the file or by the text, whichever is more precise. When the two disagree
     * the ids are right. A province id means a province of the side the address is written in, because the provinces
     * use the same ids for other names before and after the merger.
     *
     * @param text for example "12 Trần Phú, Phường 4, Quận 5, TP.HCM"
     */
    public Address read(String text, Integer provinceId, Integer districtId, Integer wardId) {
        Integer district = oldDistricts.containsKey(districtId) ? districtId : null;
        Integer ward = wards.containsKey(wardId) || oldWards.containsKey(wardId) ? wardId : null;
        AddressParser.Written written = parser.readEnd(TextNormalizer.normalize(text));
        boolean old = written == null ? isOld(provinceId, district, ward) : written.unit().old();
        AdminUnit coded = find(provinceId, district, ward, old);
        // "Hải Phòng" is a province on both sides. Its id 13 of before the merger must not become Đà Nẵng of after.
        if (written != null && coded != null && district == null && ward == null && disagrees(written.unit(), coded)) {
            AdminUnit otherSide = find(provinceId, null, null, !old);
            coded = otherSide != null && !disagrees(written.unit(), otherSide) ? otherSide : coded;
        }
        if (written == null) {
            return new Address(text, text, coded == null ? AdminAreas.UNKNOWN : coded.areas(), false);
        }
        boolean isCodeBetter = coded != null && (coded.boundary().type() > written.unit().boundary().type()
                || disagrees(written.unit(), coded));
        return new Address(text, written.street(), (isCodeBetter ? coded : written.unit()).areas(), written.unit().old());
    }

    /**
     * What a search is limited to. Ids that are not known are kept, so that places which are known to be elsewhere are
     * still left out.
     *
     * @param old whether the ids are those before the merger
     */
    public AdminAreas wanted(Integer provinceId, Integer districtId, Integer wardId, boolean old) {
        AdminUnit unit = find(provinceId, districtId, wardId, old);
        if (unit != null) {
            return unit.areas();
        }
        List<Boundary> unnamed = new ArrayList<>();
        addUnnamed(unnamed, WARD, wardId);
        addUnnamed(unnamed, DISTRICT, districtId);
        addUnnamed(unnamed, PROVINCE, provinceId);
        return old ? new AdminAreas(List.of(), unnamed) : new AdminAreas(unnamed, List.of());
    }

    /** The units on both sides of the merger that these units of an address are in. Unknown ids say nothing. */
    public AdminAreas areasOf(List<Boundary> units) {
        return read("", id(units, PROVINCE), id(units, DISTRICT), id(units, WARD)).areas();
    }

    private static Integer id(List<Boundary> units, int type) {
        return units.stream().filter(unit -> unit.type() == type).map(Boundary::id).findFirst().orElse(null);
    }

    private static void addUnnamed(List<Boundary> units, int type, Integer id) {
        if (id != null) {
            units.add(new Boundary(type, id, "", "", ""));
        }
    }

    /**
     * Whether these ids are from before the merger, which removed the districts and gave the wards new ids. A province
     * id that both sides have is taken as a new one.
     */
    public boolean isOld(Integer provinceId, Integer districtId, Integer wardId) {
        if (districtId != null || wardId != null) {
            return districtId != null || oldWards.containsKey(wardId);
        }
        return provinceId != null && !provinces.containsKey(provinceId) && oldProvinces.containsKey(provinceId);
    }

    /** The smallest unit that is named, null when it is unknown or not in the larger ones that are named with it. */
    private AdminUnit find(Integer provinceId, Integer districtId, Integer wardId, boolean old) {
        AdminUnit unit;
        if (wardId != null) {
            unit = wards.getOrDefault(wardId, oldWards.get(wardId));
        } else if (districtId != null) {
            unit = oldDistricts.get(districtId);
        } else {
            // Ids that only the old provinces have are certain. The others are taken as the search or the file says.
            unit = old || !provinces.containsKey(provinceId) ? oldProvinces.get(provinceId) : provinces.get(provinceId);
        }
        if (unit == null) {
            return null;
        }
        // The province is compared on the side of the unit only: 14 is Đà Nẵng before and Hải Phòng after the merger.
        List<Boundary> path = unit.path();
        boolean fits = (districtId == null || has(path, DISTRICT, districtId))
                && (provinceId == null || has(path, PROVINCE, provinceId));
        return fits ? unit : null;
    }

    private static boolean disagrees(AdminUnit one, AdminUnit other) {
        return one.areas().agreementWith(other.areas()) == Agreement.DIFFERENT;
    }

    private static boolean has(List<Boundary> units, int type, int id) {
        return units.stream().anyMatch(unit -> unit.type() == type && unit.id() == id);
    }
}
