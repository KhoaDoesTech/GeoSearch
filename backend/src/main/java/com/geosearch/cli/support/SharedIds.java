package com.geosearch.cli.support;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.TreeSet;

/** Finds ids that several files have: the server keeps the places of the last one. */
public final class SharedIds {

    private static final int SHOWN = 5;

    private final Set<String> seen = new HashSet<>();
    private final Set<String> shared = new TreeSet<>();

    /** @param ids of one file, each once */
    public void add(Collection<String> ids) {
        for (String id : ids) {
            if (!seen.add(id)) {
                shared.add(id);
            }
        }
    }

    public boolean isEmpty() {
        return shared.isEmpty();
    }

    @Override
    public String toString() {
        return (shared.size() == 1 ? "1 id is" : shared.size() + " ids are") + " in more than one file, such as "
                + String.join(", ", shared.stream().limit(SHOWN).map(Terminal::printable).toList());
    }
}
