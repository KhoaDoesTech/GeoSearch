package com.geosearch.search.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.geosearch.place.model.PlaceInfo;
import com.geosearch.search.model.Score;
import com.geosearch.search.model.SearchResult.Ranked;
import com.geosearch.search.model.SearchResult.Source;
import com.geosearch.search.model.SearchResult;
import com.geosearch.search.service.DuplicateMerger.Merged;
import com.geosearch.search.service.DuplicateMerger.Placed;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RankedListTest {

    private static Ranked ranked(Source source, String score) {
        PlaceInfo info = new PlaceInfo(null, null, "", score, score, List.of(), List.of(), List.of(), null, null);
        return new Ranked(new SearchResult(source, null, info, null, null), new Score(Score.MatchType.NAME,
                Integer.parseInt(score) / 100.0, new Score.Signals(1, 1, null, null, null)));
    }

    private static List<String> scores(String text) {
        return text.isEmpty() ? List.of() : List.of(text.split(" "));
    }

    /** Own places are "score" or, when VietMap returned them too, "score/results before it". */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "''         | 50 90 70    | V50 V90 V70",
            "80 20      | ''          | O80 O20",
            "20 80      | 90 70 50    | V90 O80 V70 V50 O20",
            "70         | 90 70 50    | V90 O70 V70 V50",
            "95 60      | 50 90 80 70 | O95 V50 V90 V80 V70 O60",
            "60         | 50 40 30 90 | O60 V50 V40 V30 V90",
            "60         | 50 90       | V50 V90 O60",
            "10/0 80    | 90 70       | O10 V90 O80 V70",
            "10/1 95/1  | 90 70       | O95 V90 O10 V70"})
    void vietmapKeepsItsOrderAndOwnPlacesGoBetweenByTheirScores(String own, String vietmap, String expected) {
        List<Ranked> others = scores(vietmap).stream().map(score -> ranked(Source.VIETMAP, score)).toList();
        List<Placed> places = scores(own).stream().map(place -> {
            String[] parts = place.split("/");
            return new Placed(ranked(Source.DATASET, parts[0]),
                    parts.length > 1 ? Integer.parseInt(parts[1]) : others.size());
        }).toList();

        String list = RankedList.of(new Merged(places, others), Comparator.comparing(Ranked::score)).stream()
                .map(ranked -> ranked.result().source().name().replace("DATASET", "O").replace("VIETMAP", "V")
                        + ranked.result().info().name())
                .collect(Collectors.joining(" "));

        assertThat(list).isEqualTo(expected);
    }
}
