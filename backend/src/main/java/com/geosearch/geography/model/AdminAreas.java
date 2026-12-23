package com.geosearch.geography.model;

import java.util.List;
import java.util.stream.Collectors;

/**
 * The administrative units of a place, or those a search is limited to, before and after the merger of 2025. Each list
 * goes from the smallest unit to the province and is empty when unknown. The two are never compared with each other,
 * because the provinces use the same ids for other names: 13 was Hải Phòng and is Đà Nẵng now.
 *
 * @param current ward and province
 * @param old ward, district and province
 */
public record AdminAreas(List<Boundary> current, List<Boundary> old) {

    public static final AdminAreas UNKNOWN = new AdminAreas(List.of(), List.of());

    /**
     * How these units of a place agree with the wanted ones: 0 when one differs, 1 when all are equal, and null when
     * none differs but one is not known.
     */
    public Double agreementWith(AdminAreas wanted) {
        Double now = agreement(current, wanted.current);
        Double before = agreement(old, wanted.old);
        if (now != null && now == 0 || before != null && before == 0) {
            return 0.0;
        }
        return now == null || before == null ? null : 1.0;
    }

    private static Double agreement(List<Boundary> own, List<Boundary> wanted) {
        boolean known = true;
        for (Boundary unit : wanted) {
            List<Boundary> sameLevel = own.stream().filter(other -> other.type() == unit.type()).toList();
            if (sameLevel.isEmpty()) {
                known = false;
            } else if (sameLevel.getFirst().id() != unit.id()) {
                return 0.0;
            }
        }
        return known ? 1.0 : null;
    }

    /** "Phường 4, Quận 5, Thành phố Hồ Chí Minh". */
    public static String names(List<Boundary> units) {
        return units.stream().map(Boundary::fullName).collect(Collectors.joining(", "));
    }
}
