package com.geosearch.search.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class NamePrefixesTest {

    @ParameterizedTest
    @CsvSource({"nha thuoc sao mai quan 5, nha thuoc sao mai", "orbit k le loi, orbit k", "moonlake, moonlake",
            "nha thuoc hoa mai, nha thuoc", "orbit k, orbit k", "landmark 81, ''"})
    void theNamesOfAChainStartWithItsBrand(String name, String start) {
        NamePrefixes prefixes = NamePrefixes.of(IntStream.range(0, 30).boxed()
                .flatMap(i -> Stream.of("nha thuoc sao mai so " + i, "nha thuoc sao mai tdp " + i,
                        "nha thuoc h" + i + " mai", "orbit k " + i, "moonlake"))
                .map(words -> List.of(words.split(" "))).toList());

        assertThat(String.join(" ", prefixes.commonStartOf(List.of(name.split(" "))))).isEqualTo(start);
    }

    /** The number of shops that make a chain depends on the size of the list. */
    @ParameterizedTest
    @CsvSource({"5, 0, hoa mai", "4, 0, ''", "6, 50, hoa mai", "6, 100, ''", "20, 1000, hoa mai", "19, 1000, ''",
            "20, 3000, ''", "31, 3000, hoa mai"})
    void aSmallChainHasABrandToo(int shops, int others, String start) {
        NamePrefixes prefixes = NamePrefixes.of(Stream.concat(
                IntStream.range(0, shops).mapToObj(i -> List.of("hoa", "mai", "p" + i)),
                IntStream.range(0, others).mapToObj(i -> List.of("x" + i, "y" + i))).toList());

        assertThat(String.join(" ", prefixes.commonStartOf(List.of("hoa", "mai", "le", "loi")))).isEqualTo(start);
    }

    @Test
    void aCodeBeforeTheNameIsNoBrand() {
        NamePrefixes prefixes = NamePrefixes.of(IntStream.range(0, 30).boxed()
                .flatMap(i -> Stream.of("sg0" + i + " moonmart p" + i, "hb24 p" + i))
                .map(words -> List.of(words.split(" "))).toList());

        assertThat(prefixes.commonStartOf(List.of("moonmart", "bui", "vien"))).containsExactly("moonmart");
        assertThat(prefixes.commonStartOf(List.of("hb24", "bui", "vien"))).containsExactly("hb24");
    }
}
