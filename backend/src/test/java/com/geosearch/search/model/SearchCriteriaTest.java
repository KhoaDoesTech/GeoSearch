package com.geosearch.search.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.geosearch.geography.model.AdminAreas;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SearchCriteriaTest {

    private static SearchCriteria criteria(String text) {
        return SearchCriteria.of(text, null, AdminAreas.UNKNOWN, new ScoringWeights(0.4, 0.3, 0.5, 0.2, 0.2, 10));
    }

    /** VietMap writes the word for a street into its names. Who did not type it looks for "Hàng Bạc". */
    @ParameterizedTest
    @CsvSource({"hang bac, Phố Hàng Bạc, Hàng Bạc", "8 hàng bạc, 8 Phố Hàng Bạc, 8 Hàng Bạc",
            "phố hàng bạc, Phố Hàng Bạc, Phố Hàng Bạc", "pho hang bac, Phố Hàng Bạc, Phố Hàng Bạc",
            "phở hàng bạc, Phố Hàng Bạc, Hàng Bạc", "duong tran phu, Đường Trần Phú, Đường Trần Phú",
            "tran phu tp hue, Đường Trần Phú, Trần Phú", "nguyen hue tphcm, Đường Nguyễn Huệ, Nguyễn Huệ"})
    void aStreetIsComparedAsItWasTyped(String query, String name, String compared) {
        assertThat(criteria(query).asTyped(name)).isEqualTo(compared);
    }

    @ParameterizedTest
    @CsvSource({"8 pho hang bac, pho", "8 phố hàng bạc, pho", "12/5 pho hang bac, pho", "8 duong le loi, duong",
            "pho hang bac, ''", "quan 5 pho hoa, ''", "36 quan pho hoa, ''", "8 phở hòa, ''"})
    void phoIsAStreetBehindTheNumberOfAHouse(String query, String street) {
        assertThat(criteria(query).street()).isEqualTo(street);
    }
}
