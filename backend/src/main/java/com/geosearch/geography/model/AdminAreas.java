package com.geosearch.geography.model;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The administrative units of a place, or those a search is limited to, before and after the merger of 2025. Each list
 * goes from the smallest unit to the province and is empty when unknown. The two are never compared with each other,
 * because the provinces use the same ids for other names: 13 was Hải Phòng and is Đà Nẵng now.
 *
 * @param current ward and province
 * @param old ward, district and province
 * @param split the wards of today that the old ward was split into, or the old districts that the ward of today was made
 *         from, empty when there is only one
 */
public record AdminAreas(List<Boundary> current, List<Boundary> old, List<Boundary> split) {

    public static final AdminAreas UNKNOWN = new AdminAreas(List.of(), List.of());

    public AdminAreas(List<Boundary> current, List<Boundary> old) {
        this(current, old, List.of());
    }

    /** The same when all of the wanted units are, different when one is, and unknown when that cannot be said. */
    public Agreement agreementWith(AdminAreas wanted) {
        if (isInAnotherWard(wanted)) {
            return Agreement.DIFFERENT;
        }
        Agreement now = agreement(current, wanted.current);
        Agreement before = agreement(old, wanted.old);
        return now == Agreement.DIFFERENT || before == Agreement.SAME ? now : before;
    }

    /** Whether a place can be in both. */
    public boolean canBeIn(AdminAreas other) {
        return Stream.of(Boundary.PROVINCE, Boundary.DISTRICT, Boundary.WARD)
                .noneMatch(type -> compare(other, type) == Agreement.DIFFERENT);
    }

    /**
     * Whether both are in the same unit of this type. When both are known before the merger, that says more, because
     * several units of then can be one today.
     */
    public Agreement compare(AdminAreas other, int type) {
        Agreement before = compare(old, other.old, type);
        Agreement known = before == Agreement.UNKNOWN ? compare(current, other.current, type) : before;
        boolean isAnother = known == Agreement.UNKNOWN && type == Boundary.WARD && isInAnotherWard(other);
        return isAnother ? Agreement.DIFFERENT : known;
    }

    private boolean isInAnotherWard(AdminAreas other) {
        return isOutside(split, other) || isOutside(other.split, this);
    }

    private static boolean isOutside(List<Boundary> split, AdminAreas areas) {
        return compare(split, areas.current, Boundary.WARD) == Agreement.DIFFERENT
                || compare(split, areas.old, Boundary.DISTRICT) == Agreement.DIFFERENT;
    }

    /** Every search compares the units of hundreds of places. */
    private static Agreement compare(List<Boundary> units, List<Boundary> others, int type) {
        Agreement agreement = Agreement.UNKNOWN;
        for (Boundary unit : units) {
            for (Boundary other : others) {
                if (unit.type() == type && other.type() == type) {
                    if (unit.id() == other.id()) {
                        return Agreement.SAME;
                    }
                    agreement = Agreement.DIFFERENT;
                }
            }
        }
        return agreement;
    }

    private static Agreement agreement(List<Boundary> own, List<Boundary> wanted) {
        Agreement all = Agreement.SAME;
        for (Boundary unit : wanted) {
            List<Boundary> sameLevel = own.stream().filter(other -> other.type() == unit.type()).toList();
            if (sameLevel.isEmpty()) {
                all = Agreement.UNKNOWN;
            } else if (sameLevel.getFirst().id() != unit.id()) {
                return Agreement.DIFFERENT;
            }
        }
        return all;
    }

    /** The full names of the units before and after the merger, so that a place is found by either, and by "Sài Gòn". */
    public String names() {
        String names = names(current) + " " + names(old);
        return names.contains("Hồ Chí Minh") ? names + " Sài Gòn" : names;
    }

    /** "Phường 4, Quận 5, Thành phố Hồ Chí Minh". */
    public static String names(List<Boundary> units) {
        return units.stream().map(Boundary::fullName).collect(Collectors.joining(", "));
    }
}
