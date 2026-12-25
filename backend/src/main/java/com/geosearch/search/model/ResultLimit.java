package com.geosearch.search.model;

import java.util.List;
import java.util.TreeSet;
import java.util.stream.IntStream;

/**
 * Cuts the merged list after its first results. That can leave out a whole source, for example when the name of a chain
 * matches more places of the dataset than fit. So each source keeps a share of the list, as far as it has results with
 * all query words.
 * The order never changes, only which results are left out.
 *
 * @param size how many results are returned at most
 * @param minSourceShare part of the list that is kept for each source, 0 for a plain cut
 */
public record ResultLimit(int size, double minSourceShare) {

    public List<SearchResult.Ranked> apply(List<SearchResult.Ranked> ordered) {
        if (ordered.size() <= size) {
            return ordered;
        }
        int reserved = (int) (size * minSourceShare);
        TreeSet<Integer> kept = new TreeSet<>();
        for (SearchResult.Source source : SearchResult.Source.values()) {
            if (of(source, ordered.subList(0, size)).count() < reserved) {
                of(source, ordered)
                        .filter(i -> ordered.get(i).score().match() != Score.MatchType.PARTIAL)
                        .limit(reserved)
                        .forEach(kept::add);
            }
        }
        for (int i = 0; kept.size() < size; i++) {
            kept.add(i);
        }
        return kept.stream().map(ordered::get).toList();
    }

    private static IntStream of(SearchResult.Source source, List<SearchResult.Ranked> results) {
        return IntStream.range(0, results.size()).filter(i -> results.get(i).result().source() == source);
    }
}
