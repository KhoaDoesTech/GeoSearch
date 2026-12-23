package com.geosearch.search.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.geosearch.geography.model.Address;
import com.geosearch.place.model.DisplayType;
import com.geosearch.place.model.GeoPoint;
import com.geosearch.place.model.Place;
import com.geosearch.place.model.PlaceInfo;
import com.geosearch.search.model.Score;
import com.geosearch.search.model.SearchResult.Ranked;
import com.geosearch.search.model.SearchResult.Source;
import com.geosearch.search.model.SearchResult;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DuplicateMergerTest {

    private static final Score SCORE = new Score(Score.MatchType.NAME, 1, new Score.Signals(1, 1, null, null, null));

    private static Ranked own(String id, String name, String address, Double distanceKm) {
        Place place = new Place(id, name, Address.of(address), new GeoPoint(10, 106), Map.of("Id", id));
        return new Ranked(SearchResult.dataset(place, distanceKm, DisplayType.AS_WRITTEN), SCORE);
    }

    private static Ranked vietmap(String refId, String name, String address, Double distanceKm) {
        return new Ranked(SearchResult.vietmap(new PlaceInfo(refId, distanceKm, address, name, "", List.of(), List.of(),
                List.of(), null, null)), SCORE);
    }

    /** Each result as its id or, for a place of the dataset with a VietMap twin, "id=refId". */
    private static List<String> merge(List<Ranked> dataset, List<Ranked> vietmap) {
        return DuplicateMerger.merge(dataset, vietmap).stream().map(Ranked::result).map(result -> {
            String refId = result.info().refId();
            if (result.source() == Source.VIETMAP) {
                return String.valueOf(refId);
            }
            return result.payload().get("Id") + (refId == null ? "" : "=" + refId);
        }).toList();
    }

    @Test
    void theOwnPlaceIsKeptAndTakesOverTheRefId() {
        assertThat(merge(List.of(own("c", "Chợ Phượng", "", 5.0)),
                List.of(vietmap("v", "CHỢ  PHUONG", "Hà Nội", 5.05)))).containsExactly("c=v");
    }

    @Test
    void anotherNameOrAnotherDistanceIsAnotherPlace() {
        assertThat(merge(List.of(own("c", "Chợ Phượng", "Hà Nội", 5.0)), List.of(
                vietmap("name", "Chợ Phượng Mới", "Hà Nội", 5.0), vietmap("far", "Chợ Phượng", "Hà Nội", 5.2))))
                .containsExactly("c", "name", "far");
    }

    @Test
    void oneOwnPlaceDoesNotSwallowTheBranchNextDoor() {
        assertThat(merge(List.of(own("c", "Hoa Mai", "", 5.0)), List.of(
                vietmap("other", "Hoa Mai", "Phường 1", 5.06), vietmap("same", "Hoa Mai", "Phường 2", 5.01))))
                .containsExactly("c=same", "other");
    }

    @Test
    void theClosestPairsBelongTogether() {
        assertThat(merge(
                List.of(own("c1", "Hoa Mai", "", 5.00), own("c2", "Hoa Mai", "", 5.08)),
                List.of(vietmap("v2", "Hoa Mai", "Phường 1", 5.07), vietmap("v1", "Hoa Mai", "Phường 2", 5.01))))
                .containsExactly("c1=v1", "c2=v2");
    }

    @Test
    void withoutDistancesTheAddressHasToAgree() {
        List<Ranked> external = List.of(vietmap("v", "Chợ Phượng", "Phường 1,Quận 5", null));

        assertThat(merge(List.of(own("c", "Chợ Phượng", "Quận 5", null)), external)).containsExactly("c=v");
        assertThat(merge(List.of(own("c", "Chợ Phượng", "Quận 6", null)), external)).containsExactly("c", "v");
        assertThat(merge(List.of(own("c", "Chợ Phượng", "", null)), external))
                .as("nothing says that it is the same").containsExactly("c", "v");
        assertThat(merge(List.of(own("c", "Chợ Phượng", "Quận 5", 5.0)), external))
                .as("one distance alone says nothing").containsExactly("c=v");
    }

    @Test
    void theStreetCanBeInTheNameOrInTheAddress() {
        List<Ranked> own = List.of(own("c", "Hoa Mai 12", "Trần Phú", 5.0));
        assertThat(merge(own, List.of(vietmap("v", "Hoa Mai 12 Trần Phú", "Phường 4", 5.0)))).containsExactly("c=v");
        assertThat(merge(own, List.of(vietmap("v", "Hoa Mai 12 Trần Phú", "Phường 4", 5.3)))).containsExactly("c", "v");

        List<Ranked> external = List.of(vietmap("v", "Hoa Mai 12 Trần Phú", "Phường 4, Quận 5", null));
        assertThat(merge(List.of(own("c", "Hoa Mai 12", "Trần Phú, Phường 4, Quận 5", null)), external))
                .containsExactly("c=v");
        assertThat(merge(List.of(own("c", "Hoa Mai 12", "Trần Phú", null)), external))
                .as("the same street can be in another city").containsExactly("c", "v");
    }

    @Test
    void anotherHouseOrDistrictIsAnotherBranchAtTheSameDistance() {
        List<Ranked> own = List.of(own("c", "Hoa Mai", "12 Lê Lợi, Q.1", 2.0));

        assertThat(merge(own, List.of(vietmap("v", "Hoa Mai", "99 Cách Mạng Tháng Tám, Quận 3", 2.05))))
                .containsExactly("c", "v");
        assertThat(merge(own, List.of(vietmap("v", "Hoa Mai", "Lê Lợi, Quận 3", 2.05)))).containsExactly("c", "v");
        assertThat(merge(own, List.of(vietmap("v", "Hoa Mai", "Số 12 Đường Lê Lợi, Quận 01", 2.05))))
                .containsExactly("c=v");
    }

    @Test
    void theWholePartsOfTheAddressHaveToAgree() {
        List<Ranked> external = List.of(vietmap("v", "Hoa Mai",
                "1 Lê Lợi, Phường 2, Quận 3, Thành Phố Hồ Chí Minh", null));

        assertThat(merge(List.of(own("c", "Hoa Mai", "Quận 1", null)), external)).containsExactly("c", "v");
        assertThat(merge(List.of(own("c", "Hoa Mai", "1 Lê Lợi, P.02, Q3, TP.HCM", null)), external))
                .containsExactly("c=v");
    }

    @Test
    void vietmapRepeatsAreRemoved() {
        assertThat(merge(List.of(), List.of(
                vietmap("a", "Chợ Cá", "Quận 5", 1.0), vietmap("a", "Chợ Cá Mới", "Quận 5", 1.0),
                vietmap("b", "Chợ Cá", "Quận 5", 1.0), vietmap("c", "Chợ Cá", "Quận 5", 9.0),
                vietmap("d", "Chợ Cá", "Quận 6", 1.0), vietmap(null, "Chợ Cá", "", 1.0),
                vietmap("e", "Chợ Cá", "", 1.0))))
                .containsExactly("a", "c", "d", "null", "e");
    }

    @Test
    void placesOfTheDatasetAreNeverMergedWithEachOther() {
        assertThat(merge(List.of(own("c1", "Chợ Cá", "Quận 5", 1.0), own("c2", "Chợ Cá", "Quận 5", 1.0)),
                List.of(vietmap("v", "Chợ Cá", "Quận 5", 1.0)))).containsExactly("c1=v", "c2");
    }

    @Test
    void oneOrNoSourceIsFine() {
        assertThat(merge(List.of(), List.of())).isEmpty();
        assertThat(merge(List.of(own("c", "Chợ Cá", "", null)), List.of())).containsExactly("c");
        assertThat(merge(List.of(), List.of(vietmap("v", "Chợ Cá", "", null)))).containsExactly("v");
    }
}
