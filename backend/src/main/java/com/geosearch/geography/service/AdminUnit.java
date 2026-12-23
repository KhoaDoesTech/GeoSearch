package com.geosearch.geography.service;

import com.geosearch.geography.model.AdminAreas;
import com.geosearch.geography.model.Boundary;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** One unit with its place in the tree. Compared by identity, there is only one of each. */
final class AdminUnit {

    private final Boundary boundary;
    private final AdminUnit parent;
    private final boolean old;
    /** By folded name, several units can share one. */
    private final Map<String, List<AdminUnit>> children = new HashMap<>();
    /** The units that share its area on the other side of the merger. */
    private final List<AdminUnit> counterparts = new ArrayList<>();

    AdminUnit(Boundary boundary, AdminUnit parent, boolean old) {
        this.boundary = boundary;
        this.parent = parent;
        this.old = old;
    }

    Boundary boundary() {
        return boundary;
    }

    boolean old() {
        return old;
    }

    Map<String, List<AdminUnit>> children() {
        return children;
    }

    /** An old ward can be split between several new ones, and a new one is made of several old ones. */
    static void link(AdminUnit old, AdminUnit current) {
        if (old != null && current != null && !old.counterparts.contains(current)) {
            old.counterparts.add(current);
            current.counterparts.add(old);
        }
    }

    /** The units of this unit on both sides of the merger. */
    AdminAreas areas() {
        // Districts have no counterpart, and neither do a few wards. Their province always has one.
        AdminUnit linked = this;
        while (linked.counterparts.isEmpty() && linked.parent != null) {
            linked = linked.parent;
        }
        List<Boundary> others = commonPath(linked.counterparts);
        return old ? new AdminAreas(others, path()) : new AdminAreas(path(), others);
    }

    /** This unit and those around it, up to the province. */
    List<Boundary> path() {
        List<Boundary> path = new ArrayList<>();
        for (AdminUnit unit = this; unit != null; unit = unit.parent) {
            path.add(unit.boundary);
        }
        return List.copyOf(path);
    }

    private boolean isInside(AdminUnit other) {
        return this == other || parent != null && parent.isInside(other);
    }

    /** The smallest unit that all of these are in, with those around it. Empty when they have none in common. */
    private static List<Boundary> commonPath(List<AdminUnit> units) {
        for (AdminUnit unit = units.isEmpty() ? null : units.getFirst(); unit != null; unit = unit.parent) {
            AdminUnit candidate = unit;
            if (units.stream().allMatch(other -> other.isInside(candidate))) {
                return candidate.path();
            }
        }
        return List.of();
    }
}
