package com.geosearch.search.service;

import com.geosearch.search.model.Score;
import com.geosearch.search.model.SearchResult.Ranked;
import com.geosearch.search.service.DuplicateMerger.Merged;
import com.geosearch.search.service.DuplicateMerger.Placed;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * One list of both sources. VietMap knows its own places best, so its results always keep the order in which it
 * returned them. The places of the dataset are put between them by their scores.
 */
final class RankedList {

    private record Positioned(Ranked ranked, int before) {
    }

    private RankedList() {
    }

    static List<Ranked> of(Merged merged, Comparator<Ranked> order) {
        List<Positioned> dataset = merged.dataset().stream()
                .map(place -> new Positioned(place.ranked(), before(place, merged.vietmap(), order)))
                .sorted(Comparator.comparing(Positioned::before).thenComparing(Positioned::ranked, order))
                .toList();
        List<Ranked> list = new ArrayList<>(merged.vietmap());
        // From the end, so that the positions before stay right.
        dataset.reversed().forEach(place -> list.add(place.before, place.ranked));
        return list;
    }

    /**
     * How many VietMap results come before an own place: as many as put it after most of the better ones and before most
     * of the worse ones. A place that VietMap returned too never comes later than there.
     */
    private static int before(Placed place, List<Ranked> vietmap, Comparator<Ranked> order) {
        int best = 0;
        int bestSum = 0;
        int sum = 0;
        // VietMap can know the word that is missing: "sb" is a "sân bay".
        boolean missesWords = place.ranked().score().match() == Score.MatchType.PARTIAL;
        for (int i = 0; i < vietmap.size(); i++) {
            int compared = order.compare(vietmap.get(i), place.ranked());
            sum += compared < 0 || compared == 0 && missesWords ? 1 : -1;
            if (sum >= bestSum) {
                bestSum = sum;
                best = i + 1;
            }
        }
        return Math.min(best, place.mostBefore());
    }
}
