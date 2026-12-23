package com.geosearch.search.model;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The words that many names start with before they differ, for example a brand or "Cửa Hàng Tiện Lợi". What follows
 * them counts like the start of a name: "Chợ Phượng" is the whole name of "Nhà Thuốc Hoa Mai Chợ Phượng" to someone
 * who knows the brand. They are found in the names, so nothing has to be configured.
 */
public final class NamePrefixes {

    /** A prefix is common when this many names share it, and at least this part of them. */
    private static final int MIN_SHARED = 20;
    private static final double MIN_SHARE = 0.01;
    private static final int MAX_WORDS = 6;
    /** A prefix that almost always goes on with the same word is not where the names start to differ. */
    private static final double SAME_NEXT_WORD = 0.9;

    public static final NamePrefixes NONE = new NamePrefixes(Set.of());

    private final Set<List<String>> prefixes;

    private NamePrefixes(Set<List<String>> prefixes) {
        this.prefixes = prefixes;
    }

    /** @param names the words of every name */
    public static NamePrefixes of(List<List<String>> names) {
        int threshold = Math.max(MIN_SHARED, (int) Math.ceil(names.size() * MIN_SHARE));
        Set<List<String>> found = new HashSet<>();
        // Only names that go on after the prefix, and start with a common prefix one word shorter, can have one.
        List<List<String>> candidates = names.stream().filter(name -> name.size() > 1).toList();
        for (int length = 1; length <= MAX_WORDS && candidates.size() >= threshold; length++) {
            Map<List<String>, Integer> counts = new HashMap<>();
            Map<List<String>, Integer> continuations = new HashMap<>();
            for (List<String> name : candidates) {
                counts.merge(name.subList(0, length), 1, Integer::sum);
                continuations.merge(name.subList(0, length + 1), 1, Integer::sum);
            }
            Map<List<String>, Integer> mostCommonNext = new HashMap<>();
            continuations.forEach(
                    (words, count) -> mostCommonNext.merge(words.subList(0, words.size() - 1), count, Math::max));
            Set<List<String>> shared = new HashSet<>();
            counts.forEach((prefix, count) -> {
                if (count >= threshold) {
                    shared.add(prefix);
                    if (mostCommonNext.get(prefix) < SAME_NEXT_WORD * count) {
                        found.add(List.copyOf(prefix));
                    }
                }
            });
            int next = length + 1;
            candidates = candidates.stream()
                    .filter(name -> name.size() > next && shared.contains(name.subList(0, next - 1)))
                    .toList();
        }
        return found.isEmpty() ? NONE : new NamePrefixes(found);
    }

    /**
     * Where a name can be read as starting, besides its first word: bit {@code i} is set when a common prefix ends
     * before word {@code i}. 0 when the name has no common prefix.
     */
    public int startsOf(List<String> name) {
        int starts = 0;
        for (int length = 1; length <= MAX_WORDS && length < name.size(); length++) {
            if (prefixes.contains(name.subList(0, length))) {
                starts |= 1 << length;
            }
        }
        return starts;
    }
}
