package com.geosearch.search.dto;

import static org.assertj.core.api.Assertions.assertThat;

import com.geosearch.place.model.PlaceInfo;
import com.geosearch.search.model.SearchResult;
import com.geosearch.search.model.SearchResult.Source;
import java.util.List;
import org.junit.jupiter.api.Test;

class PlaceResultTest {

    private static final PlaceInfo OLD_FORM = info("vm:old", null);
    private static final PlaceInfo VIETMAP_PLACE = info("vm:new", OLD_FORM);

    private static PlaceInfo info(String refId, PlaceInfo oldForm) {
        return new PlaceInfo(refId, null, "", "Kho", "Kho", List.of(), List.of(), List.of(), oldForm, null);
    }

    @Test
    void aPlaceOfBothSourcesHasTheIdOfTheDataset() {
        SearchResult own = new SearchResult(Source.DATASET, "HM-001", info(null, null), "10.7,106.7");

        PlaceResult joined = PlaceResult.of(own.completedBy(SearchResult.vietmap(VIETMAP_PLACE)));

        assertThat(joined.refId()).isEqualTo("HM-001");
        assertThat(joined.dataOld().refId()).isEqualTo("HM-001");
    }

    @Test
    void aResultOfVietmapKeepsItsIds() {
        PlaceResult result = PlaceResult.of(SearchResult.vietmap(VIETMAP_PLACE));

        assertThat(result.refId()).isEqualTo("vm:new");
        assertThat(result.dataOld().refId()).isEqualTo("vm:old");
    }
}
