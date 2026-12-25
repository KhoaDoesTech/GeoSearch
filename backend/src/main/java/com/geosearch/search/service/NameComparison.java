package com.geosearch.search.service;

import com.geosearch.common.util.TextNormalizer;
import com.geosearch.geography.model.AdminAreas;
import com.geosearch.geography.model.Boundary;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Reads the name of an own place and that of a VietMap result together, from the first word to the last. Each word has
 * to be in both, or to say where the place is, or to be a common one: what is left over, such as a gate or the number of
 * a branch, makes them two places. VietMap writes the street into the name: "Landmark 81 Đường Điện Biên Phủ".
 */
final class NameComparison {

    /**
     * Two names that can be those of one place.
     *
     * @param isLabelled the own name has more words, as shops of a chain are labelled: "Orbit K HM012". They are a code,
     *         words of its address, those of a branch or, behind a brand of the dataset, any
     * @param addition a word that only one of them has, null without one
     */
    record SameName(NamedStreet street, boolean isLabelled, ReadPlace.LeftOut leftOut, Addition addition) {

        /** For names on the same kind of street. */
        static final Comparator<SameName> FULLEST =
                Comparator.comparing(SameName::isLabelled).thenComparing(SameName::leftOut);
        static final Comparator<SameName> CLEAREST =
                Comparator.comparing(SameName::isLabelled).thenComparing(SameName::street).thenComparing(FULLEST);
    }

    /**
     * A company or a kind of place in front of the name that both have. It can also make it another place:
     * "Cà Phê Moonlake Landmark 81" is not "Cà Phê Landmark 81", nor is "Khách Sạn Landmark 81" the tower.
     *
     * @param words with the name
     */
    record Addition(PlaceName words, PlaceName name, boolean isCompany) {
    }

    /** The street in the name of VietMap, compared with the address of the own place. The clearest comes first. */
    enum NamedStreet {
        SAME_HOUSE, SAME, NONE,
        /** It names one, and the address of the own place does not. */
        UNKNOWN,
        OTHER;

        boolean isSame() {
            return this == SAME_HOUSE || this == SAME;
        }
    }

    /**
     * What both names say, from one word of each to the end.
     *
     * @param isShared whether the whole names have words in common, apart from a street and the kind of place
     * @param ownUnit whether only the own name has a unit there
     * @param vietmapUnit the same for the name of VietMap
     */
    private record Reading(boolean isShared, boolean ownUnit, boolean vietmapUnit, boolean isLabelled,
            NamedStreet street, Addition addition) {

        /** "Trần Phú" can be a street or a part of the name. */
        private static final Comparator<Reading> CLEAREST = Comparator.comparing(Reading::isLabelled)
                .thenComparing(reading -> !reading.isShared).thenComparing(Reading::street);

        private static Reading end(boolean isShared) {
            return new Reading(isShared, false, false, false, NamedStreet.NONE, null);
        }

        private Reading labelled() {
            return new Reading(isShared, ownUnit, vietmapUnit, true, street, addition);
        }

        private Reading with(Addition addition) {
            return new Reading(isShared, ownUnit, vietmapUnit, isLabelled, street, addition);
        }

        private Reading withUnit(boolean isOwn) {
            return new Reading(isShared, isOwn, !isOwn, isLabelled, street, addition);
        }

        /** The last street is the one that VietMap added: "Phở Thìn 13 Lò Đúc Phố Tô Hiệu". */
        private Reading on(NamedStreet named) {
            boolean isClearer = street == NamedStreet.NONE || street != NamedStreet.OTHER && named.compareTo(street) < 0;
            return new Reading(isShared, ownUnit, vietmapUnit, isLabelled, isClearer ? named : street, addition);
        }
    }

    /**
     * The units that a place is in, and the country.
     *
     * @param names by their first word, with their kind and, unless it is a number, without: "Hoa Mai 5" is a branch, not
     *         one in "Quận 5"
     * @param fullNames with their kind
     * @param byType all these names of the provinces, the districts and the wards
     * @param shortKinds the initials of the kinds of its wards and districts, such as "p" for a "Phường"
     */
    record Units(AdminAreas areas, Map<String, List<PlaceName>> names, List<PlaceName> fullNames,
            Map<Integer, List<PlaceName>> byType, Set<String> shortKinds) {

        private static final List<PlaceName> COUNTRY = Unit.shortNames("Việt Nam").toList();

        /** @param read the names of one unit, see {@link Unit#of} */
        static Units of(AdminAreas areas, Function<Boundary, Unit> read) {
            // The name of an unknown unit is empty.
            List<Unit> units = Stream.of(areas.current(), areas.old()).flatMap(List::stream)
                    .filter(unit -> !unit.name().isEmpty()).map(read).toList();
            Map<Integer, List<PlaceName>> byType = units.stream().collect(Collectors.groupingBy(Unit::type,
                    Collectors.flatMapping(unit -> unit.names.stream(), Collectors.toList())));
            return new Units(areas, byFirstWord(Stream.concat(byType.values().stream().flatMap(List::stream),
                    COUNTRY.stream())), units.stream().map(Unit::fullName).toList(), byType,
                    units.stream().filter(unit -> unit.type != Boundary.PROVINCE)
                            .map(Unit::initials).collect(Collectors.toSet()));
        }
    }

    /**
     * The names of one unit, which thousands of wards share with their province.
     *
     * @param fullName with its kind
     * @param names all of them, see {@link Units}
     * @param initials of its kind
     */
    record Unit(int type, PlaceName fullName, List<PlaceName> names, String initials) {

        static Unit of(Boundary unit) {
            PlaceName fullName = PlaceName.of(unit.fullName());
            return new Unit(unit.type(), fullName,
                    Stream.concat(shortNames(unit.name()), Stream.of(fullName)).toList(),
                    PlaceName.of(unit.prefix()).words().stream().map(word -> word.substring(0, 1))
                            .collect(Collectors.joining()));
        }

        private static Stream<PlaceName> shortNames(String name) {
            if (Character.isDigit(name.charAt(0))) {
                return Stream.empty();
            }
            PlaceName words = PlaceName.of(name);
            // "Mường Hoa Danang"
            return Stream.concat(Stream.of(words), TextNormalizer.inOneWord(words.toString()).map(PlaceName::of).stream());
        }
    }

    /** They only tell the kind of place, and one source leaves them out. */
    private static final Map<String, List<PlaceName>> COMMON = byFirstWord(Stream.of(
            "cong ty", "tnhh", "co phan", "cp", "mot thanh vien", "mtv", "chi nhanh", "cn", "cua hang", "sieu thi",
            "cua hang tien loi", "phong giao dich", "toa nha", "trung tam", "ngan hang", "thuong mai co phan",
            "doanh nghiep tu nhan", "da khoa", "trung tam thuong mai", "pho co ha noi",
            // With its accent, because "vá" is another word.
            "và", "and").map(PlaceName::of));
    /** One source can call a place a shop and the other a company, but a bank or a building is something else. */
    private static final List<List<PlaceName>> KINDS = Stream.of(List.of("ngan hang"), List.of("toa nha"),
                    List.of("cua hang", "sieu thi", "trung tam", "cong ty"))
            .map(kinds -> kinds.stream().map(PlaceName::of).toList()).toList();
    private static final List<PlaceName> SHOPS =
            Stream.of("cửa hàng", "siêu thị", "chi nhánh", "cn", "phòng giao dịch").map(PlaceName::of).toList();
    private static final List<PlaceName> BRANCH = Stream.of("chi nhanh", "cn").map(PlaceName::of).toList();
    private static final List<PlaceName> SMALL_BRANCH = List.of(PlaceName.of("phong giao dich"));
    /** How a chain numbers its shops. A smaller number is a branch, which is another place. */
    private static final Pattern CODE = Pattern.compile("[a-z]+\\d{3,}");

    private final PlaceName own;
    private final PlaceName vietmap;
    private final List<Street> streets;
    private final List<Units> units;
    /** How many words of the own name are a brand that many places of the dataset have, 0 without one. */
    private final int lengthOfBrand;
    private final ReadPlace.LeftOut leftOut;
    /** What was taken for a code is the brand: "HB24 Landmark 81" is a shop in it. */
    private final boolean isWithoutBrand;
    private final Reading[] readings;
    private final boolean[] isRead;

    private NameComparison(ReadPlace own, ReadPlace vietmap, List<PlaceName> brands) {
        this.own = own.name();
        this.vietmap = vietmap.name();
        this.streets = own.streets();
        this.units = List.of(own.units(), vietmap.units());
        this.lengthOfBrand = brands.stream().filter(brand -> this.own.hasAt(0, brand))
                .mapToInt(PlaceName::size).max().orElse(0);
        this.leftOut = own.leftOut();
        this.isWithoutBrand = leftOut == ReadPlace.LeftOut.CODE && lengthOfBrand == 0
                && brands.stream().anyMatch(brand -> brand.word(0).chars().anyMatch(Character::isDigit));
        this.readings = new Reading[2 * (this.own.size() + 1) * (this.vietmap.size() + 1)];
        this.isRead = new boolean[readings.length];
    }

    /**
     * Empty when these are the names of two places.
     *
     * @param brands what many places of the dataset start their names with, and the own one too
     */
    static Optional<SameName> of(ReadPlace own, ReadPlace vietmap, List<PlaceName> brands) {
        // Most names have nothing in common, which is seen faster than reading both.
        return own.name().sharesWords(vietmap.name()) || vietmap.name().hasNumber()
                        && own.streets().stream().anyMatch(street -> street.isHouseIn(vietmap.name()))
                ? new NameComparison(own, vietmap, brands).sameName() : Optional.empty();
    }

    private Optional<SameName> sameName() {
        Reading reading = isWithoutBrand ? null : from(0, 0, false);
        if (reading == null) {
            return Optional.empty();
        }
        // A place can be named by its address alone, then the house has to be the same.
        boolean isNamed = reading.isShared || reading.street == NamedStreet.SAME_HOUSE;
        // "UBND Phường 4 Quận 5" is another office than "UBND Quận 5", but the one of "UBND Phường 4".
        boolean isOtherUnit = (reading.ownUnit && namesUnit(vietmap) || reading.vietmapUnit && namesUnit(own))
                && !smallestUnit(own).equals(smallestUnit(vietmap));
        // "Chi nhánh Quận 1" is not the district.
        boolean isOnlyNamedAfter = isArea() && !own.isJust(vietmap);
        return isNamed && !isOtherUnit && !isOnlyNamedAfter && !isOtherKind()
                ? Optional.of(new SameName(reading.street, reading.isLabelled || isLabelled(reading.street),
                        leftOut, reading.addition))
                : Optional.empty();
    }

    /** "SG001 - Hoa Mai Trần Phú" is a numbered shop, "A1203 Hoa Mai" can be a room in it. */
    private boolean isLabelled(NamedStreet street) {
        return switch (leftOut) {
            case NOTHING -> false;
            case REMARK -> !street.isSame();
            case CODE -> !street.isSame() || streets.stream().noneMatch(part -> part.isIn(own) && part.isIn(vietmap));
        };
    }

    private static Map<String, List<PlaceName>> byFirstWord(Stream<PlaceName> names) {
        return names.collect(Collectors.groupingBy(name -> name.word(0)));
    }

    private boolean isOtherKind() {
        if (isShopAt(own, vietmap) || isShopAt(vietmap, own) || isNamedAfter(vietmap)
                || isOnly(BRANCH, SMALL_BRANCH, own, vietmap) || isOnly(BRANCH, SMALL_BRANCH, vietmap, own)) {
            return true;
        }
        return KINDS.stream().anyMatch(own::hasOneOf) && KINDS.stream().anyMatch(vietmap::hasOneOf)
                && KINDS.stream().noneMatch(kinds -> own.hasOneOf(kinds) && vietmap.hasOneOf(kinds));
    }

    /** "Cửa hàng Chợ Bến Thành" is not the market. */
    private static boolean isShopAt(PlaceName shop, PlaceName landmark) {
        return landmark.isLandmark() && SHOPS.stream().anyMatch(kind -> shop.hasAt(0, kind));
    }

    /**
     * "PGD Landmark 81" of a bank that leaves out its name is not the tower, nor is a "Cửa hàng Landmark 81" in
     * "Landmark 81, 720A Điện Biên Phủ".
     */
    private boolean isNamedAfter(PlaceName building) {
        return building.lengthOfKind() == 0 && lengthOfBrand == 0
                        && Stream.of(BRANCH, SMALL_BRANCH).flatMap(List::stream).anyMatch(kind -> own.hasAt(0, kind))
                || !building.hasOneOf(SHOPS) && SHOPS.stream().filter(kind -> own.hasAt(0, kind))
                        .map(kind -> own.part(kind.size(), own.size()))
                        .anyMatch(name -> streets.stream().anyMatch(part -> name.isJust(part.name())));
    }

    private static boolean isOnly(List<PlaceName> kind, List<PlaceName> otherKind, PlaceName name, PlaceName other) {
        return name.hasOneOf(kind) && !name.hasOneOf(otherKind) && other.hasOneOf(otherKind) && !other.hasOneOf(kind);
    }

    /** Whether the name of VietMap is only a unit or the street of the own place. */
    private boolean isArea() {
        return units.stream().anyMatch(some -> some.fullNames.stream().anyMatch(vietmap::isJust))
                || Street.startsAt(vietmap, 0) && streets.stream().map(street -> street.findAt(vietmap, 0))
                        .anyMatch(found -> found != null && found.end() == vietmap.size());
    }

    private boolean namesUnit(PlaceName name) {
        return units.stream().anyMatch(some -> name.hasOneOf(some.fullNames));
    }

    private OptionalInt smallestUnit(PlaceName name) {
        return units.stream().flatMap(some -> some.byType.entrySet().stream())
                .filter(names -> name.hasOneOf(names.getValue())).mapToInt(Map.Entry::getKey).max();
    }

    /**
     * Null when a word is left over.
     *
     * @param isShared whether the names have words in common before these
     */
    private Reading from(int i, int j, boolean isShared) {
        if (i == own.size() && j == vietmap.size()) {
            return Reading.end(isShared);
        }
        int at = 2 * (i * (vietmap.size() + 1) + j) + (isShared ? 1 : 0);
        if (!isRead[at]) {
            isRead[at] = true;
            readings[at] = read(i, j, isShared);
        }
        return readings[at];
    }

    private Reading read(int i, int j, boolean isShared) {
        Reading street = clearest(streetOfVietmap(i, j, isShared), streetOfOwn(i, j, isShared));
        Reading shared = clearest(sharedWords(i, j, isShared), sharedStreet(i, j, isShared));
        Reading left = clearest(unitOrCommonWords(i, j, isShared),
                clearest(otherStreet(i, j, isShared), clearest(label(i, j, isShared), month(i, j, isShared))));
        Reading known = clearest(clearest(street, shared), left);
        return known == null ? i == 0 && j == 0 ? kind() : company(i, j) : known;
    }

    /** "Bệnh Viện 30/4" is "Bệnh viện 30 tháng 4". */
    private Reading month(int i, int j, boolean isShared) {
        boolean isInOwn = own.isMonthAt(i);
        return i == 0 || j == 0 || isInOwn == vietmap.isMonthAt(j) || !own.word(i - 1).equals(vietmap.word(j - 1)) ? null
                : from(isInOwn ? i + 1 : i, isInOwn ? j : j + 1, isShared);
    }

    /** "Greenmed Trần Phú" is "Nhà Thuốc Greenmed Đường Trần Phú", and the other way round. */
    private Reading kind() {
        int length = own.lengthOfKind();
        int otherLength = vietmap.lengthOfKind();
        Reading rest = (length == 0) == (otherLength == 0) ? null : sharedWords(length, otherLength, false);
        if (rest == null) {
            return null;
        }
        int end = IntStream.rangeClosed(otherLength + 1, vietmap.size()).filter(i -> isWhere(vietmap, i))
                .findFirst().orElseThrow();
        return rest.with(new Addition(vietmap.part(0, end), vietmap.part(otherLength, end), false));
    }

    /** "Nhà Thuốc Abc Sao Mai" is "Nhà Thuốc Sao Mai": the company comes before the brand that both have. */
    private Reading company(int i, int j) {
        // Without a kind it can be anything: "Moonlake Landmark 81" is not the building.
        if (i == 0 || j == 0) {
            return null;
        }
        if (vietmap.hasCompanyAt(j) && !isWhere(own, i)) {
            Reading rest = sharedWords(i, j + 1, false);
            return rest == null ? null : rest.with(company(vietmap.wordsFrom(j, 1 + own.brandAt(i).size())));
        }
        Reading rest = own.hasCompanyAt(i) && !isWhere(vietmap, j) ? sharedWords(i + 1, j, false) : null;
        return rest == null ? null : rest.with(company(own.wordsFrom(i, 1 + vietmap.brandAt(j).size())));
    }

    private static Addition company(PlaceName companyAndBrand) {
        return new Addition(companyAndBrand, companyAndBrand.part(1, companyAndBrand.size()), true);
    }

    /** Whether the name goes on with the street or a unit of the place. */
    private boolean isWhere(PlaceName name, int i) {
        return i == name.size() || Street.startsAt(name, i)
                || streets.stream().anyMatch(street -> street.findAt(name, i) != null)
                || units.stream().flatMap(some -> some.names.getOrDefault(name.word(i), List.of()).stream())
                        .anyMatch(unit -> name.hasAt(i, unit));
    }

    /** The first one when both are as clear. */
    private static Reading clearest(Reading one, Reading other) {
        return one == null || other != null && Reading.CLEAREST.compare(other, one) < 0 ? other : one;
    }

    private Reading streetOfVietmap(int i, int j, boolean isShared) {
        for (Street street : streets) {
            Street.Found found = street.findAt(vietmap, j);
            Reading rest = found == null ? null : from(i, found.end(), isShared);
            if (rest == null && found != null && found.isHouse()
                    && Street.isArea(vietmap.part(found.end(), vietmap.size()))
                    && streets.stream().noneMatch(part -> Street.isArea(part.name()))) {
                rest = from(i, vietmap.size(), isShared);
            }
            if (rest != null) {
                return rest.on(found.isHouse() ? NamedStreet.SAME_HOUSE : NamedStreet.SAME);
            }
        }
        return null;
    }

    private Reading streetOfOwn(int i, int j, boolean isShared) {
        for (Street street : streets) {
            Street.Found found = street.streetAt(own, i);
            Reading rest = found == null ? null : from(found.end(), j, isShared);
            if (rest != null) {
                // "Bệnh viện Chợ Rẫy - Khoa Nhi" in "Khoa Nhi, 201B Nguyễn Chí Thanh" is a part of it.
                return street.number().isEmpty() && !vietmap.hasOneOf(List.of(street.name())) ? rest.labelled() : rest;
            }
        }
        return null;
    }

    private Reading sharedWords(int i, int j, boolean isShared) {
        PlaceName.Ends words = own.sameWords(i, vietmap, j);
        PlaceName.Ends ends = words == null ? own.sameInitials(i, vietmap, j) : words;
        return ends == null ? null
                : from(ends.end(), ends.otherEnd(), isShared || i >= own.lengthOfKind());
    }

    /** "Hoa Mai Trần Phú" and "Hoa Mai 12 Trần Phú" are "Hoa Mai Đường Trần Phú", also without an address. */
    private Reading sharedStreet(int i, int j, boolean isShared) {
        int start = streets.isEmpty() ? Street.nameAt(own, i) : i + Street.lengthOfKind(own, i);
        int otherStart = j + Street.lengthOfKind(vietmap, j);
        PlaceName.Ends street = null;
        PlaceName.Ends ends = start == i && otherStart == j ? null : own.sameWords(start, vietmap, otherStart);
        while (ends != null) {
            street = ends;
            ends = own.sameWords(ends.end(), vietmap, ends.otherEnd());
        }
        // One word can be anything: "Phố Biển" is a restaurant.
        Reading rest = street == null || street.end() == start + 1
                ? null : from(street.end(), street.otherEnd(), isShared);
        return rest == null ? null : rest.on(NamedStreet.SAME);
    }

    private Reading unitOrCommonWords(int i, int j, boolean isShared) {
        Reading reading = i < own.size() ? withoutWords(own, i, end -> from(end, j, isShared), true) : null;
        if (reading != null || j == vietmap.size()) {
            return reading;
        }
        reading = withoutWords(vietmap, j, end -> from(i, end, isShared), false);
        return reading == null && isShared && isLeftOfUnit(j) ? from(i, j + 1, isShared) : reading;
    }

    /** VietMap leaves the kind of a unit in the name, but not the unit: "Hoa Mai 12 Trần Phú P" in "Phường Chợ Quán". */
    private boolean isLeftOfUnit(int j) {
        return units.getLast().shortKinds.contains(vietmap.word(j));
    }

    private Reading withoutWords(PlaceName name, int start, IntFunction<Reading> rest, boolean isOwn) {
        for (Units some : units) {
            Reading reading = withoutOneOf(some.names, name, start, rest);
            boolean isInOneName = reading != null && !(isOwn ? reading.vietmapUnit : reading.ownUnit);
            if (isInOneName) {
                return reading.withUnit(isOwn);
            }
        }
        return withoutOneOf(COMMON, name, start, rest);
    }

    private static Reading withoutOneOf(
            Map<String, List<PlaceName>> names, PlaceName name, int start, IntFunction<Reading> rest) {
        for (PlaceName words : names.getOrDefault(name.word(start), List.of())) {
            Reading reading = name.hasAt(start, words) ? rest.apply(start + words.size()) : null;
            if (reading != null) {
                return reading;
            }
        }
        return null;
    }

    private Reading label(int i, int j, boolean isShared) {
        if (i > 0 && i < own.size() && (i == lengthOfBrand || own.isBranchAt(i))) {
            Reading rest = from(own.size(), j, isShared);
            return rest == null ? null : rest.labelled();
        }
        if (repeatsAddress(i)) {
            return from(own.size(), j, isShared);
        }
        boolean isLabel = i > 0 && i < own.size() && j == vietmap.size()
                && (CODE.matcher(own.word(i)).matches() || streets.stream().anyMatch(street -> street.has(own.word(i))));
        Reading rest = isLabel ? from(i + 1, j, isShared) : null;
        return rest == null ? null : rest.labelled();
    }

    /** "Hoa Mai Smart City" and "Hoa Mai Vinhomes Smart City" are in "Vinhomes Smart City". */
    private boolean repeatsAddress(int i) {
        return i > 0 && own.size() - i >= 2
                && streets.stream().anyMatch(street -> street.name().hasEndOf(own, i) && street.isIn(vietmap));
    }

    private Reading otherStreet(int i, int j, boolean isShared) {
        Reading rest = Street.startsAt(vietmap, j) ? from(i, vietmap.size(), isShared) : null;
        return rest == null ? null : rest.on(streets.stream()
                .allMatch(street -> street.canHaveStreetsIn(units.getLast().areas)) ? NamedStreet.UNKNOWN : NamedStreet.OTHER);
    }
}
