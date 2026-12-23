package com.geosearch.search.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.geosearch.place.model.PlaceInfo;
import com.geosearch.search.model.Score.MatchType;
import com.geosearch.search.model.SearchResult.Ranked;
import com.geosearch.search.model.SearchResult.Source;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class ResultLimitTest {

    private static Stream<Ranked> results(Source source, MatchType match, int count) {
        return IntStream.range(0, count).mapToObj(i -> new Ranked(
                new SearchResult(source, null, new PlaceInfo(
                        null, null, "", source.code() + i, "", List.of(), List.of(), List.of(), null, null), null, null),
                new Score(match, 1, new Score.Signals(1, 1, null, null, null))));
    }

    private static List<String> names(ResultLimit limit, List<Ranked> ordered) {
        return limit.apply(ordered).stream().map(ranked -> ranked.result().info().name()).toList();
    }

    private final List<Ranked> datasetFirst = Stream.concat(
            results(Source.DATASET, MatchType.NAME, 10), results(Source.VIETMAP, MatchType.NAME, 5)).toList();

    @Test
    void oneSourceCannotPushOutTheOther() {
        assertThat(names(new ResultLimit(8, 0.25), datasetFirst)).containsExactly(
                "dataset0", "dataset1", "dataset2", "dataset3", "dataset4", "dataset5", "vietmap0", "vietmap1");
    }

    @Test
    void placesThatNobodyUsesGoToTheBestResults() {
        List<Ranked> oneVietmap = Stream.concat(
                results(Source.DATASET, MatchType.NAME, 10), results(Source.VIETMAP, MatchType.NAME, 1)).toList();

        assertThat(names(new ResultLimit(8, 0.25), oneVietmap)).hasSize(8).contains("dataset6").endsWith("vietmap0");
    }

    @Test
    void resultsThatMissWordsHaveNoRightToAPlace() {
        List<Ranked> weakVietmap = Stream.concat(
                results(Source.DATASET, MatchType.NAME, 10), results(Source.VIETMAP, MatchType.PARTIAL, 5)).toList();

        assertThat(names(new ResultLimit(8, 0.25), weakVietmap)).allMatch(name -> name.startsWith("dataset"));
    }

    @Test
    void nothingIsReservedInAVeryShortListOrWithoutAShare() {
        assertThat(names(new ResultLimit(1, 0.25), datasetFirst)).containsExactly("dataset0");
        assertThat(names(new ResultLimit(8, 0), datasetFirst)).allMatch(name -> name.startsWith("dataset"));
    }

    @Test
    void aListThatFitsIsNotTouched() {
        assertThat(new ResultLimit(15, 0.5).apply(datasetFirst)).isSameAs(datasetFirst);
    }
}
