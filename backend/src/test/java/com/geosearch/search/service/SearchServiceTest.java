package com.geosearch.search.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.Assertions.within;

import com.geosearch.geography.model.Address;
import com.geosearch.geography.model.Boundary;
import com.geosearch.place.model.GeoPoint;
import com.geosearch.place.model.Place;
import com.geosearch.place.model.PlaceInfo;
import com.geosearch.search.config.SearchProperties;
import com.geosearch.search.engine.PlaceSearchEngine;
import com.geosearch.search.model.Score.MatchType;
import com.geosearch.search.model.ScoringWeights;
import com.geosearch.search.model.SearchCriteria;
import com.geosearch.search.model.SearchOutcome;
import com.geosearch.search.model.SearchQuery.Circle;
import com.geosearch.search.model.SearchResult.Ranked;
import com.geosearch.search.model.SearchResult;
import com.geosearch.support.Params;
import com.geosearch.support.SampleData;
import com.geosearch.support.VietmapStub;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SearchServiceTest {

    private static final GeoPoint HANOI = new GeoPoint(20.95, 105.7);
    private static final Map<String, String> PAYLOAD = Map.of("Id", "c1", "Phone", "1900");
    private static final String FULL = "Nhà Thuốc Hoa Mai Chợ Phượng";
    private static final String REORDERED = "Nhà Thuốc Hoa Mai Cổ Phượng Chợ";
    private static final String VIETMAP_BODY = """
            [
              {"ref_id": "exact", "name": "Chợ Phượng", "address": "Hà Nội", "distance": 30.0},
              {"ref_id": "weak", "name": "Chợ Lớn", "address": "Quận 5,Thành Phố Hồ Chí Minh", "distance": 0.5},
              {"ref_id": "broken", "name": null}
            ]""";

    private static final List<Place> PLACES = List.of(
            new Place("c1", FULL, Address.of(""), HANOI, PAYLOAD),
            new Place("c2", REORDERED, Address.of(""), HANOI, Map.of()));

    /** With enough names of one brand, what follows the brand is read like the start of a name. */
    private static final List<Place> BRANDED = Stream.concat(PLACES.stream(), IntStream.range(0, 20)
                    .mapToObj(i -> new Place("b" + i, "Nhà Thuốc Hoa Mai K" + i, Address.of(""), HANOI, Map.of())))
            .toList();

    private static SearchOutcome search(VietmapStub stub, List<Place> places, Map<String, String> params)
            throws Exception {
        return search(stub, VietmapStub.searchProperties(), places, params);
    }

    private static SearchOutcome search(VietmapStub stub, SearchProperties properties, List<Place> places,
            Map<String, String> params) throws Exception {
        PlaceSearchEngine engine = new PlaceSearchEngine();
        engine.replace(places);
        SearchService service = new SearchService(engine, stub.client("test-key"), SampleData.DIRECTORY);
        return service.search(Params.query(params, properties));
    }

    private static List<Ranked> results(VietmapStub stub, Map<String, String> params) throws Exception {
        return search(stub, PLACES, params).results();
    }

    private static Address in(int provinceId) {
        return SampleData.DIRECTORY.read("", provinceId, null, null);
    }

    private static List<String> names(List<Ranked> results) {
        return results.stream().map(ranked -> ranked.result().info().name()).toList();
    }

    @Test
    void exactNamesComeFirstAndOwnPlacesFirstOnATie() throws Exception {
        try (VietmapStub stub = VietmapStub.ok(VIETMAP_BODY)) {
            SearchOutcome response = search(stub, BRANDED, Map.of("text", "chợ phượng"));

            assertThat(response.results())
                    .extracting(r -> r.result().info().name(), r -> r.result().source(), r -> r.score().match())
                    .containsExactly(
                            tuple(FULL, SearchResult.Source.DATASET, MatchType.EXACT),
                            tuple("Chợ Phượng", SearchResult.Source.VIETMAP, MatchType.EXACT),
                            tuple(REORDERED, SearchResult.Source.DATASET, MatchType.NAME),
                            tuple("Chợ Lớn", SearchResult.Source.VIETMAP, MatchType.PARTIAL));
            Ranked own = response.results().get(0);
            assertThat(own.score().value()).isEqualTo(1);
            assertThat(own.result().payload()).isEqualTo(PAYLOAD);
            assertThat(own.result().point()).isEqualTo("20.95,105.7");
            assertThat(own.result().info().refId()).isNull();
            Ranked external = response.results().get(1);
            assertThat(external.score().value()).as("same words, same score").isEqualTo(1);
            assertThat(external.result().info().refId()).isEqualTo("exact");
            assertThat(external.result().point()).isNull();
            assertThat(external.result().payload()).isNull();
            assertThat(external.result().info().distance()).as("no distance without a focus").isNull();
            assertThat(response.datasetError()).isNull();
            assertThat(response.vietmapError()).isNull();
        }
    }

    @Test
    void aNearPlaceWithAnotherNameNeverBeatsTheExactOne() throws Exception {
        String body = """
                [{"name": "Cafe Chợ", "address": "Phường 1", "distance": 0.1}]""";
        try (VietmapStub stub = VietmapStub.ok(body)) {
            List<Ranked> results = results(stub, Map.of("text", "cho phuong", "focus", "10.7,106.7"));

            assertThat(names(results)).startsWith(FULL).endsWith("Cafe Chợ");
            assertThat(results.getLast().score().value()).as("higher score, lower kind of match")
                    .isGreaterThan(results.getFirst().score().value());
        }
    }

    @Test
    void priorityCanGoFirstOrOnlyBreakTies() throws Exception {
        try (VietmapStub stub = VietmapStub.ok(VIETMAP_BODY)) {
            assertThat(names(search(stub, BRANDED, Map.of("text", "cho phuong", "priority", "vietmap")).results()))
                    .containsExactly("Chợ Phượng", "Chợ Lớn", FULL, REORDERED);
            assertThat(names(search(stub, BRANDED,
                            Map.of("text", "cho phuong", "priority", "vietmap", "priority_mode", "tie")).results()))
                    .containsExactly("Chợ Phượng", FULL, REORDERED, "Chợ Lớn");
            assertThat(names(search(stub, BRANDED,
                            Map.of("text", "cho phuong", "priority", "dataset", "priority_mode", "TIE")).results()))
                    .containsExactly(FULL, "Chợ Phượng", REORDERED, "Chợ Lớn");
        }
    }

    @Test
    void tiePriorityComesBeforeTheNearerPlace() throws Exception {
        String body = """
                [{"name": "Chợ Phượng", "distance": 0.0}]""";
        List<Place> places = List.of(new Place("c1", "Chợ Phượng", Address.of(""), new GeoPoint(20.99, 105.7), Map.of()));
        try (VietmapStub stub = VietmapStub.ok(body)) {
            // Without a distance weight both get the same score, only their distances differ.
            SearchProperties configured = VietmapStub.searchProperties();
            SearchProperties properties = new SearchProperties(
                    new ScoringWeights(0.4, 0.3, 0, 0.2, 0.2, 10), configured.results());
            Map<String, String> params = Map.of("text", "cho phuong", "focus", "20.95,105.7");
            assertThat(search(stub, properties, places, params).results()).extracting(r -> r.result().source())
                    .as("equal score: the nearer one").containsExactly(SearchResult.Source.VIETMAP, SearchResult.Source.DATASET);

            var preferred = new java.util.HashMap<>(params);
            preferred.put("priority", "dataset");
            preferred.put("priority_mode", "tie");
            assertThat(search(stub, properties, places, preferred).results()).extracting(r -> r.result().source())
                    .containsExactly(SearchResult.Source.DATASET, SearchResult.Source.VIETMAP);
        }
    }

    /** The place is 10.38 km to the east, for VietMap 0.1 degrees of 111.352 km. */
    @Test
    void theDistanceOfVietmapIsNotTheOneOnTheEarth() throws Exception {
        String body = """
                [{"ref_id": "v", "name": "Chợ Phượng", "address": "Xã A", "distance": 11.1352}]""";
        List<Place> places = List.of(new Place("c1", "Chợ Phượng", Address.of(""), new GeoPoint(21, 105.9), Map.of()));
        try (VietmapStub stub = VietmapStub.ok(body)) {
            assertThat(search(stub, VietmapStub.searchProperties(), places,
                    Map.of("text", "cho phuong", "focus", "21,105.8")).results())
                    .singleElement()
                    .satisfies(r -> {
                        assertThat(r.result().info().refId()).isEqualTo("v");
                        assertThat(r.result().info().distance()).isCloseTo(10.38, within(0.01));
                    });
        }
    }

    /** Many places of one kind are no chain, and the same place must not depend on the name that was typed. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Nhà Thuốc Sao Mai | Nhà Thuốc Sao Mai | Nhà Thuốc Abc Sao Mai | sao mai     | v",
            "Nhà Thuốc Sao Mai | Nhà Thuốc Sao Mai | Nhà Thuốc Abc Sao Mai | abc sao mai | v",
            "Nhà Thuốc           | Nhà Thuốc Sao Mai | Nhà Thuốc Abc Sao Mai | sao mai     | v",
            "Villa               | Villa Hoa Hồng      | Villa Anna Hoa Hồng     | hoa hong      | ",
            "Mầm Non             | Mầm Non Hoa Mai     | Mầm Non Kidzone Hoa Mai | hoa mai       | "})
    void theOwnPlacesTellWhatABrandIs(String start, String name, String other, String text, String refId)
            throws Exception {
        GeoPoint point = new GeoPoint(21, 105.9);
        List<Place> places = Stream.concat(IntStream.range(0, 25).mapToObj(i -> new Place("b" + i, start + " K" + i,
                        Address.of(""), HANOI, Map.of())),
                Stream.of(name + " Trần Phú", "ABC Sao Mai 2")
                        .map(one -> new Place("c1", one, Address.of(""), point, Map.of())))
                .toList();
        String body = """
                [{"ref_id": "v", "name": "%s Trần Phú", "distance": 11.1352, "boundaries": [{"type": 2, "id": %d}]},
                 {"ref_id": "w", "name": "Nhà Thuốc Abc Sao Mai", "distance": 5,
                  "boundaries": [{"type": 2, "id": %d}]}]""".formatted(other, wardId("Phường Ba Đình"),
                wardId("Phường Hoàn Kiếm"));
        try (VietmapStub stub = VietmapStub.ok(body)) {
            assertThat(search(stub, VietmapStub.searchProperties(), places,
                    Map.of("text", text, "focus", "21,105.8")).results())
                    .filteredOn(r -> "c1".equals(r.result().id())).singleElement()
                    .extracting(r -> r.result().info().refId()).isEqualTo(refId);
        }
    }

    private static long wardId(String name) {
        return SampleData.DIRECTORY.read(name + ", Thành phố Hà Nội", null, null, null).writtenUnits().getFirst().id();
    }

    /** Shops on a street do not come before the street or the house itself. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "tran phu hoi an         | Đường Trần Phú     | v c1 c2", "trần phú              | Đường Trần Phú     | v c2 c1",
            "tran phu tp da nang     | Đường Trần Phú     | v c2",
            "duong tran phu hoi an   | Đường Trần Phú     | v c1 c2", "12 tran phu           | 12 Đường Trần Phú  | v c1 c2",
            "12 tran phu hoi an      | 12 Đường Trần Phú  | v c1 c2", "72a tran phu quang nam | 72A Phố Trần Phú   | v c1",
            "faifo coffee tran phu   | Đường Trần Phú     | c1 v",
            "pho tran phu            | Phố Trần Phú       | v c2", "12 pho tran phu     | 12 Phố Trần Phú    | v c1 c2"})
    void aTypedAddressIsTheAddress(String text, String name, String expected) throws Exception {
        List<Place> places = List.of(
                new Place("c1", "Faifo Coffee", Address.of("12 Trần Phú, Hội An, Quảng Nam"), HANOI, Map.of()),
                new Place("c2", "Bánh Mì Trần Phú", Address.of("12 Trần Phú, Phường Hội An, TP. Đà Nẵng"), HANOI, Map.of()));
        String body = """
                [{"ref_id": "v", "name": "%s", "address": "Phường Hội An, Thành phố Đà Nẵng",
                  "boundaries": [{"type": 2, "id": %d}]}]""".formatted(name, SampleData.DIRECTORY
                .read("Phường Hội An, Thành phố Đà Nẵng", null, null, null).writtenUnits().getFirst().id());
        try (VietmapStub stub = VietmapStub.ok(body)) {
            assertThat(search(stub, VietmapStub.searchProperties(), places, Map.of("text", text)).results())
                    .extracting(r -> r.result().id() == null ? r.result().info().refId() : r.result().id())
                    .containsExactly(expected.split(" "));
        }
    }

    /** "sb" is the "sân bay" to VietMap. */
    @Test
    void aLineOfVietmapComesBeforeOwnPlacesThatMissAsManyWords() throws Exception {
        List<Place> places = List.of(new Place("c1", "Chợ Đêm Phú Quốc", Address.of("Phú Quốc"), HANOI, Map.of()),
                new Place("c2", "Chợ Hôm", Address.of("Phố Huế"), HANOI, Map.of()));
        String body = """
                [{"ref_id": "v", "name": "Cảng Hàng Không Quốc Tế Phú Quốc", "address": "Đặc khu Phú Quốc"}]""";
        try (VietmapStub stub = VietmapStub.ok(body)) {
            assertThat(search(stub, VietmapStub.searchProperties(), places, Map.of("text", "sb phu quoc")).results())
                    .extracting(r -> r.result().source())
                    .containsExactly(SearchResult.Source.VIETMAP, SearchResult.Source.DATASET);
            assertThat(search(stub, VietmapStub.searchProperties(), places, Map.of("text", "phu quoc")).results())
                    .extracting(r -> r.result().source()).as("all words")
                    .containsExactly(SearchResult.Source.DATASET, SearchResult.Source.VIETMAP);
        }
    }

    /** Not after the same house in another city, although VietMap has it by its name. */
    @Test
    void anOwnPlaceAtTheTypedHouseIsWhereItIsNear() throws Exception {
        List<Place> places = List.of(new Place("c1", "Hoa Mai", Address.of("42 Trần Phú, Hà Nội"), HANOI, Map.of()));
        String body = """
                [{"ref_id": "v", "name": "42 Đường Trần Phú", "address": "Thành phố Đà Nẵng", "distance": 600}]""";
        try (VietmapStub stub = VietmapStub.ok(body)) {
            assertThat(search(stub, VietmapStub.searchProperties(), places,
                    Map.of("text", "42 tran phu", "focus", HANOI.lat() + "," + HANOI.lng())).results())
                    .extracting(r -> r.result().source())
                    .containsExactly(SearchResult.Source.DATASET, SearchResult.Source.VIETMAP);
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "nha thuoc hoa mai  | NT Hoa Mai 01     | FULL",    "nhà hàng hoa mai | NH Hoa Mai  | FULL",
            "nha thuoc hoa mai  | NK Hoa Mai 01     | ",        "nha thuoc hoa mai | NT Hoa Lan  | ",
            "s102 smart city    | S1.02 Smart City  | NAME",    "s1.02 smart city  | S1.02 Smart City | EXACT",
            "s1 02 smart        | S1.02 Smart City  | NAME"})
    void aListCanHaveShortForms(String text, String name, MatchType match) throws Exception {
        List<Place> places = List.of(new Place("c1", name, Address.of("12 Trần Phú"), HANOI, Map.of()));
        try (VietmapStub stub = VietmapStub.ok("[]")) {
            assertThat(search(stub, places, Map.of("text", text)).results())
                    .extracting(r -> r.score().match()).isEqualTo(Stream.ofNullable(match).toList());
        }
    }

    @Test
    void farAwayTheDistanceIsAsExactAsNearTheFocus() throws Exception {
        String body = """
                [{"ref_id": "v", "name": "Chợ Phượng Đường Trần Phú", "address": "Xã A", "distance": 556.76}]""";
        List<Place> places = List.of(
                new Place("c1", "Chợ Phượng", Address.of("12 Trần Phú"), new GeoPoint(16, 105.8), Map.of()));
        try (VietmapStub stub = VietmapStub.ok(body)) {
            assertThat(search(stub, VietmapStub.searchProperties(), places,
                    Map.of("text", "cho phuong", "focus", "21,105.8")).results())
                    .extracting(r -> r.result().info().refId()).containsExactly("v");
        }
    }

    @Test
    void theSamePlaceFromBothSourcesAppearsOnce() throws Exception {
        String body = """
                [
                  {"ref_id": "v1", "name": "Nhà Thuốc Hoa Mai Chợ Phượng", "address": "Xã A", "distance": 0.05},
                  {"ref_id": "v2", "name": "Chợ Phượng Mới", "address": "Xã B", "distance": 3.0},
                  {"ref_id": "v3", "name": "Chợ Phượng Mới", "address": "Xã B", "distance": 3.0},
                  {"ref_id": "v4", "name": "Nhà Thuốc Hoa Mai Chợ Phượng", "address": "Xã C", "distance": 9.0}
                ]""";
        try (VietmapStub stub = VietmapStub.ok(body)) {
            List<Ranked> results = results(stub, Map.of("text", "cho phuong", "focus", "20.95,105.7"));

            assertThat(results).extracting(r -> r.result().info().refId())
                    .containsExactly("v1", "v2", "v3", null, "v4");
            assertThat(results).filteredOn(r -> "v1".equals(r.result().info().refId()))
                    .singleElement()
                    .satisfies(r -> {
                        assertThat(r.result().source()).isEqualTo(SearchResult.Source.DATASET);
                        assertThat(r.result().payload()).isEqualTo(PAYLOAD);
                    });
        }
    }

    @Test
    void withoutAFocusAddressesDecideWhetherPlacesAreTheSame() throws Exception {
        Address cuaNam = SampleData.DIRECTORY.read("Phường Cửa Nam, Hà Nội", null, null, null);
        String body = """
                [
                  {"ref_id": "v1", "name": "Chợ Phượng", "address": "Phường Bến Thành,Thành phố Hồ Chí Minh"},
                  {"ref_id": "v2", "name": "Chợ Mới", "address": "Phường Cửa Nam,Thành phố Hà Nội",
                   "boundaries": [{"type": 2, "id": %d}, {"type": 0, "id": %d}]}
                ]"""
                .formatted(cuaNam.areas().current().getFirst().id(), cuaNam.areas().current().getLast().id());
        List<Place> places = List.of(
                new Place("c1", "Chợ Mới", cuaNam, HANOI, Map.of()),
                new Place("c2", "Chợ Phượng", Address.of(""), HANOI, Map.of()));
        try (VietmapStub stub = VietmapStub.ok(body)) {
            assertThat(search(stub, places, Map.of("text", "cho")).results())
                    .extracting(r -> r.result().info().name(), r -> r.result().source(), r -> r.result().info().refId())
                    .containsExactlyInAnyOrder(
                            tuple("Chợ Mới", SearchResult.Source.DATASET, "v2"),
                            tuple("Chợ Phượng", SearchResult.Source.DATASET, null),
                            tuple("Chợ Phượng", SearchResult.Source.VIETMAP, "v1"));
        }
    }

    @Test
    void theWantedCityFiltersOwnPlacesLikeVietmapDoes() throws Exception {
        // VietMap filters by itself. Old and new provinces use the same ids, so those of its results are not compared.
        String body = """
                [{"name": "Chợ Cá VM", "boundaries": [{"type": 0, "id": 99, "full_name": "Một tỉnh có mã cũ"}]}]""";
        List<Place> places = List.of(
                new Place("north", "Chợ Cá", in(11), HANOI, Map.of()),
                new Place("unknown", "Chợ Cá", Address.of(""), new GeoPoint(20.96, 105.7), Map.of()),
                new Place("south", "Chợ Cá", in(12), new GeoPoint(20.97, 105.7), Map.of()));
        try (VietmapStub stub = VietmapStub.ok(body)) {
            List<Ranked> results = search(stub, places, Map.of("text", "cho ca", "cityId", "12")).results();

            assertThat(results).extracting(r -> r.result().info().name(), r -> r.score().signals().region())
                    .as("an unknown city counts as another one")
                    .containsExactly(tuple("Chợ Cá", 1.0), tuple("Chợ Cá VM", 1.0), tuple("Chợ Cá", 0.0));
            assertThat(stub.requests()).singleElement()
                    .satisfies(uri -> assertThat(uri.getQuery()).contains("cityId=12"));
            assertThat(search(stub, places, Map.of("text", "cho ca")).results())
                    .hasSize(4)
                    .allSatisfy(r -> assertThat(r.score().signals().region()).isNull());
        }
    }

    @Test
    void circleAndLayersAlsoFilterOwnPlaces() throws Exception {
        try (VietmapStub stub = VietmapStub.ok("[]")) {
            Map<String, String> circle = Map.of("text", "cho phuong",
                    "circle_center", "(10.7,106.7)", "circle_radius", "5000");
            assertThat(results(stub, circle)).isEmpty();
            assertThat(results(stub, Map.of("text", "cho phuong",
                    "circle_center", "20.95,105.7", "circle_radius", "100"))).hasSize(2);
            assertThat(results(stub, Map.of("text", "cho phuong", "layers", "city,ward"))).isEmpty();
            assertThat(results(stub, Map.of("text", "cho phuong", "layers", "poi"))).hasSize(2);
        }
    }

    @Test
    void onlyTheRequestedSourcesAreSearched() throws Exception {
        try (VietmapStub stub = VietmapStub.ok(VIETMAP_BODY)) {
            SearchOutcome own = search(stub, PLACES, Map.of("text", "cho phuong", "sources", "Dataset"));
            assertThat(own.results()).extracting(r -> r.result().source())
                    .containsExactly(SearchResult.Source.DATASET, SearchResult.Source.DATASET);
            assertThat(own.vietmapError()).isNull();
            assertThat(stub.requests()).as("no quota used").isEmpty();

            assertThat(names(results(stub, Map.of("text", "cho phuong", "sources", "vietmap"))))
                    .containsExactly("Chợ Phượng", "Chợ Lớn");
            for (String both : List.of("", "dataset,vietmap", "vietmap, dataset")) {
                assertThat(results(stub, Map.of("text", "cho phuong", "sources", both))).hasSize(4);
            }
            assertThat(results(stub, Map.of("text", "cho phuong", "sources", "dataset", "layers", "ward")))
                    .isEmpty();
        }
    }

    @Test
    void ownPlacesThatMatchFarLessThanVietmapAreLeftOut() throws Exception {
        String body = """
                [{"ref_id": "v", "name": "197 Đường Trần Phú", "address": "Phường 4, Quận 5, Thành phố Hồ Chí Minh"}]""";
        List<Place> places = List.of(
                new Place("noDistrict", "Tiệm Lan", Address.of("197 Trần Phú"), HANOI, Map.of()),
                new Place("typo", "Tiệm Cúc", Address.of("197 Trần Phi, Quận 5"), HANOI, Map.of()),
                new Place("wholeName", "Trần Phú", Address.of(""), HANOI, Map.of()),
                new Place("noise", "Tiệm Huệ", Address.of("12 Trần Hưng Đạo, Quận 5"), HANOI, Map.of()));
        Map<String, String> params = Map.of("text", "197 tran phu quan 5");

        try (VietmapStub stub = VietmapStub.ok(body)) {
            SearchOutcome outcome = search(stub, places, params);
            assertThat(outcome.results()).extracting(r -> r.result().id())
                    .contains("noDistrict", "typo").doesNotContain("noise");
            assertThat(outcome.total().dataset()).isEqualTo(outcome.results().size() - 1);
        }
        try (VietmapStub stub = VietmapStub.ok("[]")) {
            assertThat(search(stub, places, params).results()).extracting(r -> r.result().id())
                    .as("the others miss words too").contains("noise");
        }
    }

    @Test
    void ownPlacesThatMatchFarLessThanAnotherOneAreLeftOut() throws Exception {
        List<Place> places = List.of(
                new Place("typed", "Bệnh Viện Từ Dũ", Address.of("284 Cống Quỳnh"), HANOI, Map.of()),
                new Place("noise", "Tiệm Lan", Address.of("12 Nguyễn Du"), HANOI, Map.of()));
        try (VietmapStub stub = VietmapStub.ok("[]")) {
            assertThat(search(stub, places, Map.of("text", "bnhh vien tu du")).results())
                    .extracting(r -> r.result().id()).containsExactly("typed");
        }
    }

    @Test
    void anOwnPlaceWhoseWholeNameWasTypedStaysWithoutAnAddress() throws Exception {
        String body = """
                [{"ref_id": "v", "name": "Chợ Phượng Phố Huế", "address": "Phường Hai Bà Trưng, Thành phố Hà Nội"}]""";
        List<Place> places = List.of(
                new Place("c", "Chợ Phượng", Address.of(""), HANOI, Map.of()),
                new Place("other", "Quán Hà Nội", Address.of("12 Lê Lợi"), HANOI, Map.of()));
        try (VietmapStub stub = VietmapStub.ok(body)) {
            assertThat(search(stub, places, Map.of("text", "cho phuong ha noi")).results())
                    .extracting(r -> r.result().id()).contains("c").doesNotContain("other");
        }
    }

    @ParameterizedTest
    @CsvSource({"nhà thuốc greenmed, Greenmed Lê Lợi, Nhà Thuốc Greenmed",
            "nhà thuốc tây sao mai, Nhà Thuốc ABC Sao Mai, Nhà Thuốc Sao Mai"})
    void aNewShopIsInAShortListAlsoWhenTheKindIsTypedBeforeItsName(String query, String name, String vietmap)
            throws Exception {
        String body = IntStream.range(0, 10).mapToObj(i -> """
                {"ref_id": "v%d", "name": "%s Đường Số %d", "address": "Phường Sài Gòn, Thành phố Hồ Chí Minh"}"""
                .formatted(i, vietmap, i)).collect(Collectors.joining(",", "[", "]"));
        List<Place> places = List.of(new Place("new", name, Address.of("12 Lê Lợi"), HANOI, Map.of()));
        try (VietmapStub stub = VietmapStub.ok(body)) {
            assertThat(search(stub, places, Map.of("text", query, "limit", "5")).results())
                    .extracting(r -> r.result().id()).contains("new");
        }
    }

    @Test
    void branchesOfAChainAtTheSameDistanceAreDifferentPlaces() throws Exception {
        String body = """
                [
                  {"ref_id": "east", "name": "Chợ Phượng Mới", "address": "Phường 1", "distance": 0.50},
                  {"ref_id": "west", "name": "Chợ Phượng Mới", "address": "Phường 9", "distance": 0.52}
                ]""";
        try (VietmapStub stub = VietmapStub.ok(body)) {
            assertThat(results(stub, Map.of("text", "cho phuong", "focus", "10.7,106.7", "sources", "vietmap")))
                    .extracting(r -> r.result().info().refId()).containsExactly("east", "west");
        }
    }

    @Test
    void wordsWithoutASpaceAreScoredLikeSeparateOnes() throws Exception {
        String body = """
                [{"ref_id": "v", "name": "Nhà Thuốc Hưng Yên", "address": "Tỉnh Hưng Yên"}]""";
        try (VietmapStub stub = VietmapStub.ok(body)) {
            assertThat(results(stub, Map.of("text", "nhathuoc"))).hasSize(3)
                    .allSatisfy(r -> assertThat(r.score().value()).isEqualTo(1));
        }
    }

    @Test
    void tellsHowManyResultsThereWereBeforeTheCut() throws Exception {
        try (VietmapStub stub = VietmapStub.ok(VIETMAP_BODY)) {
            SearchOutcome outcome = search(stub, PLACES, Map.of("text", "cho phuong", "limit", "1"));

            assertThat(outcome.results()).hasSize(1);
            assertThat(outcome.total()).isEqualTo(new SearchOutcome.Total(2, 2));
        }
    }

    @Test
    void aTwinBehindTheLimitIsStillRecognised() throws Exception {
        String body = """
                [{"ref_id": "v", "name": "Chợ Phượng 3", "distance": 0.0}]""";
        List<Place> places = IntStream.range(0, 5).mapToObj(i -> new Place(
                "c" + i, "Chợ Phượng " + i, Address.of(""), HANOI, Map.of())).toList();
        try (VietmapStub stub = VietmapStub.ok(body)) {
            SearchOutcome outcome = search(stub, places,
                    Map.of("text", "cho phuong", "focus", "20.95,105.7", "limit", "2", "priority", "vietmap"));

            assertThat(outcome.total()).isEqualTo(new SearchOutcome.Total(5, 0));
            assertThat(outcome.results()).allMatch(r -> r.result().source() == SearchResult.Source.DATASET);
        }
    }

    /** VietMap knows its own order best, also where the first results miss a word of the query. */
    @Test
    void withoutOwnPlacesTheLimitOnlyCutsTheAnswerOfVietmap() throws Exception {
        String body = IntStream.rangeClosed(1, 10)
                .mapToObj(i -> "{\"ref_id\": \"v%d\", \"name\": \"Bệnh Viện Chợ Rẫy%s\", \"distance\": %d}"
                        .formatted(i, i == 5 || i > 8 ? " Cổng 3" : " Khoa " + i, i))
                .collect(Collectors.joining(", ", "[", "]"));
        try (VietmapStub stub = VietmapStub.ok(body)) {
            for (int limit : new int[] {1, 4, 8, 10}) {
                assertThat(search(stub, List.of(), Map.of("text", "bv cho ray cong 3", "limit", "" + limit)).results())
                        .extracting(r -> r.result().info().refId())
                        .containsExactlyElementsOf(IntStream.rangeClosed(1, limit).mapToObj(i -> "v" + i).toList());
            }
        }
    }

    @Test
    void aTwinBehindTheLimitCanBeginWithAnotherWord() throws Exception {
        List<Place> places = IntStream.range(0, 12).mapToObj(i -> new Place("c" + i, "Lo.op Mart",
                SampleData.DIRECTORY.read(i + " Lê Lợi, Phường 4, Quận " + (i < 11 ? "Gò Vấp" : "5") + ", TP.HCM",
                        null, null, null),
                HANOI, Map.of())).toList();
        List<Boundary> ward = places.getLast().address().areas().current();
        String body = """
                [{"ref_id": "v", "name": "Siêu Thị Loopmart Đường Lê Lợi", "address": "%s",
                  "boundaries": [{"type": 2, "id": %d}, {"type": 0, "id": %d}]}]"""
                .formatted(ward.getFirst().fullName(), ward.getFirst().id(), ward.getLast().id());
        try (VietmapStub stub = VietmapStub.ok(body)) {
            assertThat(search(stub, places, Map.of("text", "lo.op mart", "limit", "2")).total().vietmap()).isZero();
        }
    }

    /** The wards along a street are often confused, so another ward does not rule it out. */
    @Test
    void aTwinBehindTheLimitCanBeInTheNextWard() throws Exception {
        Address ownWard = SampleData.DIRECTORY.read("120 Lê Duẩn, Phường Cửa Nam, Quận Hoàn Kiếm, Hà Nội", null, null, null);
        List<Boundary> nextWard =
                SampleData.DIRECTORY.read("Phường Văn Miếu-Quốc Tử Giám, Hà Nội", null, null, null).areas().current();
        List<Place> places = List.of(
                new Place("near", "Chợ Phượng", Address.of(""), new GeoPoint(20.951, 105.7), Map.of()),
                new Place("twin", "Chợ Phượng", ownWard, new GeoPoint(20.965, 105.7), Map.of()));
        String body = """
                [{"ref_id": "v1", "name": "Chợ Phượng Đường Lê Duẩn", "address": "Phường Văn Miếu-Quốc Tử Giám, Hà Nội",
                  "distance": 1.67, "boundaries": [{"type": 2, "id": %d}, {"type": 0, "id": %d}]}]"""
                .formatted(nextWard.getFirst().id(), nextWard.getLast().id());
        try (VietmapStub stub = VietmapStub.ok(body)) {
            SearchOutcome outcome = search(stub, places,
                    Map.of("text", "cho phuong", "focus", "20.95,105.7", "limit", "1"));

            assertThat(outcome.total().vietmap()).as("joined with the twin").isZero();
        }
    }

    @Test
    void limitAppliesToTheMergedList() throws Exception {
        try (VietmapStub stub = VietmapStub.ok(VIETMAP_BODY)) {
            assertThat(results(stub, Map.of("text", "cho phuong", "limit", "3"))).hasSize(3);
            assertThat(results(stub, Map.of("text", "cho phuong", "limit", "1", "priority", "vietmap")))
                    .singleElement().extracting(r -> r.result().source()).isEqualTo(SearchResult.Source.VIETMAP);
        }
    }

    @Test
    void datasetResultsSurviveAVietmapFailure() throws Exception {
        try (VietmapStub stub = new VietmapStub(401, "", Duration.ZERO)) {
            SearchOutcome response = search(stub, PLACES, Map.of("text", "cho phuong", "priority", "vietmap"));

            assertThat(response.vietmapError()).isNotNull();
            assertThat(response.results()).extracting(r -> r.result().source())
                    .containsExactly(SearchResult.Source.DATASET, SearchResult.Source.DATASET);
        }
    }

    @Test
    void vietmapResultsSurviveADatasetFailure() throws Exception {
        try (VietmapStub stub = VietmapStub.ok(VIETMAP_BODY)) {
            SearchProperties properties = VietmapStub.searchProperties();
            PlaceSearchEngine broken = new PlaceSearchEngine() {
                @Override
                public Matches search(SearchCriteria criteria, Circle circle) {
                    throw new IllegalStateException("index is broken");
                }
            };
            SearchOutcome outcome = new SearchService(broken, stub.client("test-key"), SampleData.DIRECTORY)
                    .search(Params.query(Map.of("text", "cho phuong"), properties));

            assertThat(outcome.datasetError()).isEqualTo("Dataset search failed.");
            assertThat(names(outcome.results())).containsExactly("Chợ Phượng", "Chợ Lớn");
        }
    }

    @Test
    void placesThatAreNotLoadedAreReportedWithTheResultsOfVietmap() throws Exception {
        try (VietmapStub stub = VietmapStub.ok(VIETMAP_BODY)) {
            PlaceSearchEngine empty = new PlaceSearchEngine();
            SearchService service = new SearchService(empty, stub.client("test-key"), SampleData.DIRECTORY);
            Function<String, SearchOutcome> search = sources -> service.search(
                    Params.query(Map.of("text", "cho phuong", "sources", sources), VietmapStub.searchProperties()));

            assertThat(search.apply("").datasetError()).as("there are none").isNull();
            empty.expectPlaces(true);
            assertThat(search.apply("").datasetError()).contains("not loaded");
            assertThat(search.apply("").results()).hasSize(2);
            assertThat(search.apply("vietmap").datasetError()).as("not asked for").isNull();
            empty.upsert(PLACES);
            assertThat(search.apply("").datasetError()).isNull();
        }
    }

    @Test
    void unusualVietmapDataDoesNotBreakTheSearch() throws Exception {
        String body = """
                [null, 5, "x", {}, {"name": [1], "address": 7, "distance": "far", "boundaries": "none"}]""";
        try (VietmapStub stub = VietmapStub.ok(body)) {
            List<Ranked> results = results(stub,
                    Map.of("text", "cho phuong", "focus", "20.95,105.7", "cityId", "1"));

            assertThat(results).allSatisfy(r -> assertThat(r.score().value()).isBetween(0.0, 1.0));
            assertThat(results).filteredOn(r -> r.result().source() == SearchResult.Source.DATASET).hasSize(2);
            assertThat(results).as("results without name and address are dropped")
                    .noneMatch(r -> r.result().info().name().isBlank() && r.result().info().address().isBlank());
        }
    }

    @Test
    void bothSourcesHaveTheFieldsOfVietmap() throws Exception {
        String body = """
                [{"ref_id": "new", "name": "12 Chợ Phượng", "address": "Phường B, Tỉnh C", "distance": 0.01,
                  "display": "12 Chợ Phượng, Phường B, Tỉnh C", "categories": ["1002-1"],
                  "boundaries": [{"type": 2, "id": 7, "name": "B", "prefix": "Phường", "full_name": "Phường B"}],
                  "entry_points": [{"ref_id": "gate", "name": "Cổng 1"}],
                  "data_old": {"ref_id": "old", "name": "12 Chợ Phượng", "address": "Xã A", "distance": 0.01,
                               "data_old": null},
                  "data_new": null}]""";
        List<Place> places = List.of(
                new Place("twin", "12 Chợ Phượng", Address.of("Đường D"), HANOI, PAYLOAD),
                new Place("alone", "Chợ Phượng Mới", Address.of(""), HANOI, PAYLOAD));
        try (VietmapStub stub = VietmapStub.ok(body)) {
            Map<String, String> params = Map.of("text", "cho phuong", "focus", "20.95,105.7", "display_type", "5");

            assertThat(search(stub, places, params).results()).extracting(r -> r.result().info())
                    .containsExactlyInAnyOrder(
                            new PlaceInfo("new", 0.0, "Đường D", "12 Chợ Phượng", "12 Chợ Phượng, Đường D",
                                    List.of(new Boundary(2, 7, "B", "Phường", "Phường B")),
                                    List.of("1002-1"), List.of(new PlaceInfo.EntryPoint("gate", "Cổng 1")),
                                    new PlaceInfo("old", 0.01, "Xã A", "12 Chợ Phượng", "12 Chợ Phượng, Xã A", List.of(),
                                            List.of(), List.of(), null, null), null),
                            new PlaceInfo(null, 0.0, "", "Chợ Phượng Mới", "Chợ Phượng Mới", List.of(), List.of(),
                                    List.of(), null, null));
        }
    }

    @ParameterizedTest
    @CsvSource({"5, data_old", "6, data_new"})
    void theOtherAddressOfBothSourcesHasTheFieldsOfVietmapToo(String type, String other) throws Exception {
        String body = """
                [{"ref_id": "main", "name": "Chợ Phượng Đường Trần Phú", "address": "Phường Chợ Quán, Thành phố Hồ Chí Minh",
                  "distance": 0.01, "boundaries": [],
                  "%s": {"ref_id": "other", "name": "Chợ Phượng Đường Trần Phú", "address": "Phường 4, Quận 5",
                         "categories": ["1002-1"], "entry_points": [{"ref_id": "gate", "name": "Cổng 1"}]}}]"""
                .formatted(other);
        Address address = SampleData.DIRECTORY.read("197 Trần Phú, P.4, Q.5, TP.HCM", null, null, null);
        List<Place> places = List.of(new Place("c", "Chợ Phượng", address, HANOI, Map.of()));
        try (VietmapStub stub = VietmapStub.ok(body)) {
            PlaceInfo info = search(stub, places, Map.of("text", "cho phuong", "focus", "20.95,105.7", "display_type", type))
                    .results().getFirst().result().info();

            PlaceInfo variant = type.equals("5") ? info.dataOld() : info.dataNew();
            assertThat(info.refId()).isEqualTo("main");
            assertThat(variant.refId()).isEqualTo("other");
            assertThat(variant.categories()).containsExactly("1002-1");
            assertThat(variant.entryPoints()).containsExactly(new PlaceInfo.EntryPoint("gate", "Cổng 1"));
            assertThat(variant.address()).startsWith("197 Trần Phú, ");
        }
    }

    @Test
    void theDisplayTypeAlsoFormatsOwnPlaces() throws Exception {
        Address address = SampleData.DIRECTORY.read("197 Trần Phú, P.4, Q.5, TP.HCM", null, null, null);
        List<Place> places = List.of(new Place("c", "Chợ Phượng", address, HANOI, Map.of()));
        try (VietmapStub stub = VietmapStub.ok("[]")) {
            String now = "197 Trần Phú, Phường Chợ Quán, Thành phố Hồ Chí Minh";
            String before = "197 Trần Phú, Phường 4, Quận 5, Thành phố Hồ Chí Minh";
            Map<String, String> expected = Map.of("1", now, "2", before, "3", address.text(), "5", now, "6", before);

            for (String type : expected.keySet()) {
                PlaceInfo info = search(stub, places, Map.of("text", "cho phuong", "display_type", type))
                        .results().getFirst().result().info();
                assertThat(info.address()).as(type).isEqualTo(expected.get(type));
                assertThat(info.display()).as(type).isEqualTo("Chợ Phượng, " + expected.get(type));
                assertThat(info.boundaries()).as(type).extracting(Boundary::id)
                        .containsExactly(expected.get(type).equals(now)
                                ? new Integer[] {18700, 12} : new Integer[] {656652, 1292, 12});
                assertThat(info.dataOld() == null ? null : info.dataOld().address()).as(type)
                        .isEqualTo(type.equals("5") ? before : null);
                assertThat(info.dataNew() == null ? null : info.dataNew().address()).as(type)
                        .isEqualTo(type.equals("6") ? now : null);
            }
        }
    }

    @Test
    void placesAreFoundByTheOldAndTheNewNamesOfTheirArea() throws Exception {
        Address address = SampleData.DIRECTORY.read("197 Trần Phú, Phường 4, Quận 5, TP.HCM", null, null, null);
        List<Place> places = List.of(new Place("c", "Chợ Phượng", address, HANOI, Map.of()));
        try (VietmapStub stub = VietmapStub.ok("[]")) {
            for (String text : List.of("cho phuong quan 5", "cho phuong ho chi minh", "cho phuong phuong cho quan")) {
                assertThat(search(stub, places, Map.of("text", text)).results()).as(text)
                        .singleElement().extracting(r -> r.score().match()).isEqualTo(MatchType.FULL);
            }
            assertThat(search(stub, places, Map.of("text", "Chợ Phượng, 197 Trần Phú, Phường 4, Quận 5, TP.HCM"))
                    .results()).as("the display text").singleElement()
                    .extracting(r -> r.score().match()).isEqualTo(MatchType.EXACT);
        }
    }

    @Test
    void vietmapPlacesAreFoundByTheOldNamesOfTheirAreaToo() throws Exception {
        Address address = SampleData.DIRECTORY.read("Phường 4, Quận 5, TP.HCM", null, null, null);
        Boundary ward = address.areas().current().getFirst();
        Boundary province = address.areas().current().getLast();
        String body = """
                [{"ref_id": "v", "name": "Orbit K Đường Trần Phú", "address": "%s, %s", "distance": 1.0, "boundaries": [
                  {"type": 2, "id": %d, "name": "", "prefix": "", "full_name": "%s"},
                  {"type": 0, "id": %d, "name": "", "prefix": "", "full_name": "%s"}]}]""".formatted(
                ward.fullName(), province.fullName(), ward.id(), ward.fullName(), province.id(), province.fullName());
        try (VietmapStub stub = VietmapStub.ok(body)) {
            for (String text : List.of("orbit k quan 5", "orbit k q5", "orbit k " + ward.fullName())) {
                assertThat(results(stub, Map.of("text", text, "focus", "10.77,106.7"))).as(text)
                        .extracting(r -> r.score().match()).containsExactly(MatchType.FULL);
            }
            assertThat(results(stub, Map.of("text", "orbit k quan 8", "focus", "10.77,106.7")))
                    .extracting(r -> r.score().match()).containsExactly(MatchType.PARTIAL);
        }
    }

    /** VietMap has the street in the name, which can fit the query better than the own name. */
    @Test
    void aPlaceOfBothSourcesRanksByItsBetterScore() throws Exception {
        String body = """
                [
                  {"ref_id": "v1", "name": "Landmark 81 Đường Điện Biên Phủ", "address": "Hồ Chí Minh", "distance": 0.01},
                  {"ref_id": "v2", "name": "Trái Cây Landmark 81 Đường Điện Biên Phủ", "address": "", "distance": 0.01}
                ]""";
        List<Place> places = List.of(new Place("c", "Landmark 81", Address.of("720A Điện Biên Phủ"), HANOI, Map.of()));
        try (VietmapStub stub = VietmapStub.ok(body)) {
            assertThat(search(stub, places, Map.of("text", "landmark 81 dien bien phu", "focus", "20.95,105.7"))
                    .results()).extracting(r -> r.result().info().refId()).containsExactly("v1", "v2");
        }
    }

    @Test
    void anIdMeansAnotherProvinceBeforeAndAfterTheMerger() throws Exception {
        List<Place> places = List.of(
                new Place("dn", "Chợ Cá", SampleData.DIRECTORY.read("Quận Hải Châu, Đà Nẵng", null, null, null), HANOI, Map.of()),
                new Place("hp", "Chợ Cá", SampleData.DIRECTORY.read("Quận Lê Chân, Hải Phòng", null, null, null), HANOI, Map.of()));
        try (VietmapStub stub = VietmapStub.ok("[]")) {
            for (Map<String, String> params : List.of(Map.of("cityId", "13"), Map.of("cityId", "13", "admin_new", "true"),
                    Map.of("cityId", "14", "admin_new", "false"))) {
                Map<String, String> all = new java.util.HashMap<>(params);
                all.put("text", "cho ca");
                assertThat(search(stub, places, all).results()).as(params.toString())
                        .singleElement().extracting(r -> r.result().info().address()).isEqualTo("Quận Hải Châu, Đà Nẵng");
                assertThat(stub.requests().getLast().getQuery())
                        .contains("admin_new=" + params.getOrDefault("admin_new", "true"));
            }
        }
    }

    @Test
    void blankTextReturnsNothing() throws Exception {
        try (VietmapStub stub = VietmapStub.ok(VIETMAP_BODY)) {
            assertThat(results(stub, Map.of("text", " -- "))).isEmpty();
        }
    }

    /** Gates and shops of a place can be closer than the place itself. VietMap puts the place first. */
    @Test
    void withoutOwnPlacesTheAnswerOfVietmapStaysAsItIs() throws Exception {
        String body = """
                [
                  {"ref_id": "place", "name": "Mien Dong Bus Station", "address": "Xã A", "distance": 4.3},
                  {"ref_id": "new", "name": "Bến Xe Miền Đông Mới", "address": "Xã B", "distance": 17.2},
                  {"ref_id": "gate", "name": "Bến Xe Miền Đông", "address": "Xã A", "distance": 4.2},
                  {"ref_id": "same", "name": "Bến Xe Miền Đông", "address": "Xã A", "distance": 4.2}
                ]""";
        List<Place> places = List.of(
                new Place("bus", "Bến Xe Miền Đông", Address.of("Xã A"), new GeoPoint(20.9877, 105.7), PAYLOAD),
                new Place("far", "Bãi Xe Miền Đông", Address.of("Xã C"), HANOI, PAYLOAD));
        try (VietmapStub stub = VietmapStub.ok(body)) {
            Map<String, String> params = Map.of("text", "Bến xe miền Đông", "focus", "20.95,105.7");
            for (SearchOutcome outcome : List.of(search(stub, List.of(), params), search(stub, PLACES, params),
                    search(stub, places, Map.of("text", "Bến xe miền Đông", "focus", "20.95,105.7", "sources", "vietmap")))) {
                assertThat(outcome.results()).extracting(r -> r.result().info().refId())
                        .containsExactly("place", "new", "gate", "same");
                assertThat(outcome.total()).isEqualTo(new SearchOutcome.Total(0, 4));
            }
            assertThat(stub.requests()).allSatisfy(uri -> assertThat(uri.getQuery()).contains("text=Bến xe miền Đông"));

            assertThat(search(stub, places, params).results())
                    .extracting(r -> r.result().id() == null ? r.result().info().refId() : r.result().id())
                    .startsWith("bus", "new").doesNotContain("place", "gate", "same");
        }
    }
}
