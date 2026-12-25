package com.geosearch.search.engine;

import static org.assertj.core.api.Assertions.assertThat;

import com.geosearch.search.model.NamePrefixes;
import com.geosearch.search.model.PlaceText;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class PrefixSuggesterTest {

    /** "Nhà Thuốc" is what most names start with. */
    private static final NamePrefixes BRAND = NamePrefixes.of(
            IntStream.range(0, 30).mapToObj(i -> List.of("nha", "thuoc", "x" + i)).toList());

    private static PrefixSuggester suggester(String... names) throws Exception {
        return new PrefixSuggester(Arrays.stream(names).map(name -> PlaceText.of(name, "", "")).toList(), BRAND);
    }

    private static Set<Integer> lookup(PrefixSuggester suggester, List<String> words, int maxKeys) {
        return PrefixSuggester.lookup(List.of(suggester), new int[] {0}, words, maxKeys, position -> true);
    }

    @Test
    void matchesFromTheStartOfAnyWord() throws Exception {
        PrefixSuggester suggester = suggester("Nhà Thuốc Chợ Bình Minh", "Nhà Thuốc Chợ Cá");

        assertThat(lookup(suggester, List.of("nha", "thu"), 10)).containsExactly(0, 1);
        assertThat(lookup(suggester, List.of("cho", "bi"), 10)).containsExactly(0);
        assertThat(lookup(suggester, List.of("min"), 10)).containsExactly(0);
        assertThat(lookup(suggester, List.of("binh", "cho"), 10)).isEmpty();
    }

    @Test
    void returnsEveryPlaceSharingAKey() throws Exception {
        assertThat(lookup(suggester("Nhà Thuốc TDP 7", "Nhà thuốc Tdp 7", "Nhà Thuốc Chợ TDP 7"), List.of("tdp", "7"), 1))
                .containsExactly(0, 1, 2);
    }

    @Test
    void survivesMorePlacesPerKeyThanLuceneCanStore() throws Exception {
        String[] names = IntStream.range(0, 20_000).mapToObj(i -> "Số " + i + " Hà Nội").toArray(String[]::new);

        PrefixSuggester suggester = suggester(names);

        assertThat(lookup(suggester, List.of("ha", "noi"), 10)).as("a search scores at most so many")
                .hasSize(PrefixSuggester.MAX_PLACES);
        assertThat(lookup(suggester, List.of("19999"), 10)).containsExactly(19_999);
    }

    @Test
    void survivesNamesLongerThanLuceneCanStore() throws Exception {
        PrefixSuggester suggester = suggester("đường ".repeat(6000) + "cuối");

        assertThat(lookup(suggester, List.of("duong", "du"), 10)).containsExactly(0);
        assertThat(lookup(suggester, List.of("cuoi"), 10)).containsExactly(0);
    }

    @Test
    void strongKeysAreKeptWhenThereAreTooMany() throws Exception {
        assertThat(lookup(suggester("Nhà Thuốc A Chợ B", "Nhà Thuốc Chợ C"), List.of("cho"), 1)).containsExactly(1);
    }
}
