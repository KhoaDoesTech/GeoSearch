package com.geosearch.search.model;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * The words that many names start with before they differ, for example a brand or "Cửa Hàng Tiện Lợi". What follows
 * them counts like the start of a name: "Chợ Phượng" is the whole name of "Nhà Thuốc Hoa Mai Chợ Phượng" to someone
 * who knows the brand. They are found in the names, so nothing has to be configured.
 */
public final class NamePrefixes {

    /** A prefix is common when this many names share it, and at least this part of them. */
    private static final int MIN_SHARED = 20;
    private static final double MIN_SHARE = 0.01;
    /** Of a small dataset fewer are enough: a chain can have only ten shops. */
    private static final int MIN_SHARED_OF_FEW = 5;
    private static final double MIN_SHARE_OF_FEW = 0.1;
    private static final int MAX_WORDS = 6;
    /** In front of a name it is no brand, unless many names share it as they do "HB24". */
    private static final Pattern CODE = Pattern.compile("[a-z]{1,6}\\d{2,}");
    /** A prefix that almost always goes on with the same word is not where the names start to differ. */
    private static final double SAME_NEXT_WORD = 0.9;

    public static final NamePrefixes NONE = new NamePrefixes(Set.of(), Set.of());

    private final Set<List<String>> prefixes;
    /** Whole names that many places have. */
    private final Set<List<String>> names;

    private NamePrefixes(Set<List<String>> prefixes, Set<List<String>> names) {
        this.prefixes = prefixes;
        this.names = names;
    }

    /** @param names the words of every name */
    public static NamePrefixes of(List<List<String>> names) {
        int enough = Math.clamp((long) (names.size() * MIN_SHARE_OF_FEW), MIN_SHARED_OF_FEW, MIN_SHARED);
        int threshold = Math.max(enough, (int) Math.ceil(names.size() * MIN_SHARE));
        return of(withoutCodes(names, threshold), threshold);
    }

    /** "SG001 - Hoa Mai" starts with its brand too. */
    private static List<List<String>> withoutCodes(List<List<String>> names, int threshold) {
        Map<String, Long> codes = names.stream().filter(name -> name.size() > 1).map(List::getFirst)
                .filter(word -> CODE.matcher(word).matches())
                .collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
        return codes.isEmpty() ? names : names.stream()
                .map(name -> name.size() > 1 && codes.getOrDefault(name.getFirst(), (long) threshold) < threshold
                        ? name.subList(1, name.size()) : name)
                .toList();
    }

    private static NamePrefixes of(List<List<String>> names, int threshold) {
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
        return new NamePrefixes(found, namesOfAtLeast(threshold, names));
    }

    private static Set<List<String>> namesOfAtLeast(int threshold, List<List<String>> names) {
        Map<List<String>, Integer> counts = new HashMap<>();
        names.forEach(name -> counts.merge(name, 1, Integer::sum));
        return counts.entrySet().stream().filter(name -> name.getValue() >= threshold)
                .map(name -> List.copyOf(name.getKey())).collect(Collectors.toUnmodifiableSet());
    }

    /** The most words at the start of this name that many others start with too. */
    public List<String> commonStartOf(List<String> name) {
        return names.contains(name) || prefixes.contains(name) ? name
                : name.subList(0, Integer.SIZE - 1 - Integer.numberOfLeadingZeros(startsOf(name) | 1));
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
