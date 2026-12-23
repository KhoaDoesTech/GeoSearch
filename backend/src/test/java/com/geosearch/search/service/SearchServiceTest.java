package com.geosearch.search.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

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
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class SearchServiceTest {

    private static final GeoPoint HANOI = new GeoPoint(20.95, 105.7);
    private static final Map<String, String> PAYLOAD = Map.of("Id", "c1", "Phone", "1900");
    private static final String FULL = "Nhà Thuốc Hoa Mai Chợ Phượng";
    private static final String REORDERED = "Nhà Thuốc Hoa Mai Cổ Phượng Chợ";
    private static final String VIETMAP_BODY = """
            [
              {"ref_id": "weak", "name": "Chợ Lớn", "address": "Quận 5,Thành Phố Hồ Chí Minh", "distance": 0.5},
              {"ref_id": "exact", "name": "Chợ Phượng", "address": "Hà Nội", "distance": 30.0},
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
        SearchService service = new SearchService(engine, stub.client("test-key"));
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
                    .containsExactlyInAnyOrder("v1", "v2", "v4", null);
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
        String body = """
                [
                  {"ref_id": "v1", "name": "12 Chợ Phượng", "address": "Phường 1"},
                  {"ref_id": "v2", "name": "Chợ Mới", "address": "Xã A,Tỉnh B"}
                ]""";
        List<Place> places = List.of(
                new Place("c1", "Chợ Mới", Address.of("Xã A"), HANOI, Map.of()),
                new Place("c2", "12 Chợ Phượng", Address.of(""), HANOI, Map.of()));
        try (VietmapStub stub = VietmapStub.ok(body)) {
            assertThat(search(stub, places, Map.of("text", "cho")).results())
                    .extracting(r -> r.result().info().name(), r -> r.result().source(), r -> r.result().info().refId())
                    .containsExactlyInAnyOrder(
                            tuple("Chợ Mới", SearchResult.Source.DATASET, "v2"),
                            tuple("12 Chợ Phượng", SearchResult.Source.DATASET, null),
                            tuple("12 Chợ Phượng", SearchResult.Source.VIETMAP, "v1"));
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
            SearchOutcome outcome = new SearchService(broken, stub.client("test-key"))
                    .search(Params.query(Map.of("text", "cho phuong"), properties));

            assertThat(outcome.datasetError()).isEqualTo("Dataset search failed.");
            assertThat(names(outcome.results())).containsExactly("Chợ Phượng", "Chợ Lớn");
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
}
