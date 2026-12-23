package com.geosearch.place.model;

import java.util.AbstractMap;
import java.util.AbstractSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

/**
 * Every column of one row, in the order of the source. Rows of one source share the column names, so that only the values take
 * memory: a large file has millions of them.
 */
public final class Payload extends AbstractMap<String, String> {

    private final String[] columns;
    private final String[] values;

    /**
     * @param columns unique names, shared by the rows and not changed afterwards
     * @param values one per column, never null
     */
    public Payload(String[] columns, String[] values) {
        this.columns = columns;
        this.values = values;
    }

    @Override
    public String get(Object column) {
        for (int i = 0; i < columns.length; i++) {
            if (columns[i].equals(column)) {
                return values[i];
            }
        }
        return null;
    }

    @Override
    public Set<Map.Entry<String, String>> entrySet() {
        return new AbstractSet<>() {
            @Override
            public Iterator<Map.Entry<String, String>> iterator() {
                return IntStream.range(0, columns.length)
                        .<Map.Entry<String, String>>mapToObj(i -> new SimpleImmutableEntry<>(columns[i], values[i]))
                        .iterator();
            }

            @Override
            public int size() {
                return columns.length;
            }
        };
    }
}
