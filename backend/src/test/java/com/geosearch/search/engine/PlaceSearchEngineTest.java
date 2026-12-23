package com.geosearch.search.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.geosearch.common.exception.ApiException;
import com.geosearch.common.exception.ErrorCode;
import com.geosearch.common.util.TextNormalizer;
import com.geosearch.geography.model.Address;
import com.geosearch.geography.model.AdminAreas;
import com.geosearch.geography.model.Boundary;
import com.geosearch.place.model.GeoPoint;
import com.geosearch.place.model.Place;
import com.geosearch.search.config.SearchProperties;
import com.geosearch.search.engine.PlaceSearchEngine.Hit;
import com.geosearch.search.model.PlaceText;
import com.geosearch.search.model.Score;
import com.geosearch.search.model.SearchCriteria;
import com.geosearch.search.model.SearchQuery.Circle;
import com.geosearch.support.SampleData;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/** Uses the sample data and the real configuration. The API key is blank so that VietMap is never called. */
@SpringBootTest(properties = "geosearch.vietmap.api-key=")
class PlaceSearchEngineTest {

    private static final String BRAND = "Nhà Thuốc Hoa Mai ";

    @Autowired
    private PlaceSearchEngine engine;

    @Autowired
    private SearchProperties properties;

    @BeforeAll
    static void loadSampleData(@Autowired PlaceSearchEngine engine) throws IOException {
        engine.replace(SampleData.load().places());
    }

    private PlaceSearchEngine engineWith(List<Place> places) {
        PlaceSearchEngine other = new PlaceSearchEngine();
        other.replace(places);
        return other;
    }

    /** The id of the row of the sample data with this name after the brand. */
    private String id(String name) {
        return engine.all().stream()
                .filter(place -> place.name().equals(BRAND + name))
                .findFirst()
                .orElseThrow()
                .id();
    }

    private static AdminAreas province(int id) {
        return new AdminAreas(List.of(new Boundary(0, id, "", "", "")), List.of());
    }

    private static Address in(int provinceId, String text) {
        return new Address(text, text, province(provinceId), false);
    }

    private static Place place(String id, String name) {
        return new Place(id, name, Address.of(""), new GeoPoint(20.9, 105.7), Map.of("Id", id, "Phone", "1900 6928"));
    }

    private List<Hit> search(PlaceSearchEngine target, String query, GeoPoint origin, int limit) {
        SearchCriteria criteria = SearchCriteria.of(query, origin, AdminAreas.UNKNOWN, properties.weights());
        return target.search(criteria, null).hits().stream().limit(limit).toList();
    }

    private List<Hit> search(String query, GeoPoint origin, int limit) {
        return search(engine, query, origin, limit);
    }

    private List<String> names(String query, GeoPoint origin) {
        return names(query, origin, 50);
    }

    private List<String> names(String query, GeoPoint origin, int limit) {
        return search(query, origin, limit).stream().map(hit -> hit.place().name().replace(BRAND, "")).toList();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "chợ phượng                          | Chợ Phượng",
            "CHO PHUO                            | Chợ Phượng",
            "phượng chợ                          | Chợ Phượng",
            "nhà thuốc chợ phượng                | Chợ Phượng",
            "nha thuoc hoa mai cho phuong        | Chợ Phượng",
            "cho phuogn                          | Chợ Phượng",
            "chợ phượng hà nội                   | Chợ Phượng",
            "phan chu trinh go vap               | 204-204A-204B",
            "bình minh                           | Bình Minh",
            "ngã ba                              | Ngã Ba",
            "tl963                               | 57 TL963",
            "ct7b ho sen                         | Tòa Nhà CT7B KĐT  Nam Hồ Sen",
            "nhà thuốc hoa mai văn giang hưng yên | 85 Văn Giang",
            "+chợ* AND (phượng)~ :/\\           | Chợ Phượng",
            "chợ chợ phượng phượng               | Chợ Phượng",
            "💊 chợ 🏥 phượng                    | Chợ Phượng",
            "chophuong                           | Chợ Phượng",
            "chophu                              | Chợ Phượng",
            "nhathuochoamai chophuong            | Chợ Phượng",
            "tdp8                                | TDP 8",
            "km57                                | KM 57",
            "KM  57,                             | KM 57",
    })
    void ranksTheExpectedPlaceFirst(String query, String expected) {
        assertThat(names(query, null)).first().isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"hà", "hạ", "chợ", "ngã tư", "thửa đất", "đường tỉnh", "toà nhà", "Quốc Lộ 10", "bình mi",
            "nhà th", "nhá thớ", "nhà thuôc", "NHÀ THUỐC", "nha\u0300 thuo\u0302\u0301c", "đ", "Đường"})
    void accentsOnlyChangeTheOrder(String query) {
        GeoPoint origin = new GeoPoint(10.03, 105.77);

        assertThat(search(query, origin, 1_000))
                .isNotEmpty()
                .extracting(Hit::place)
                .containsExactlyInAnyOrderElementsOf(search(TextNormalizer.removeAccents(query), origin, 1_000)
                        .stream().map(Hit::place).toList());
    }

    @ParameterizedTest
    @CsvSource({"hạ, Chợ Hạ", "hà, Chợ Hà", "Hạ, Chợ Hạ", "chợ hạ, Chợ Hạ", "cho ha, Chợ Hà", "chợ há, Chợ Hà"})
    void placesWithTheTypedAccentsComeFirst(String query, String first) {
        PlaceSearchEngine markets = engineWith(List.of(
                new Place("a", "Chợ Hà", Address.of(""), new GeoPoint(21, 105), Map.of()),
                new Place("b", "Chợ Hạ", Address.of(""), new GeoPoint(21.1, 105), Map.of())));

        assertThat(search(markets, query, null, 5))
                .extracting(hit -> hit.place().name())
                .hasSize(2)
                .first().isEqualTo(first);
    }

    @Test
    void theSameToneDecidesBetweenEqualPlaces() {
        PlaceSearchEngine markets = engineWith(List.of(place("a", "Chợ Phượng"), place("b", "Chợ Phương")));

        assertThat(search(markets, "chợ phương", null, 5)).extracting(hit -> hit.place().id()).containsExactly("b", "a");
        assertThat(search(markets, "chợ phượng", null, 5)).extracting(hit -> hit.place().id()).containsExactly("a", "b");
        assertThat(search(markets, "cho phuong", null, 5)).extracting(hit -> hit.place().id()).containsExactly("a", "b");
    }

    @Test
    void namesThatDifferByAccentsAreTwoResults() {
        PlaceSearchEngine neighbours = engineWith(List.of(place("a", "Lê Lai Tân"), place("b", "Lê Lài Tân")));

        assertThat(search(neighbours, "lê lài tân", null, 5)).extracting(hit -> hit.place().id())
                .containsExactly("b", "a");
    }

    @ParameterizedTest
    @CsvSource({"4ps, Pizza 4P's", "mcdonalds, McDonald’s", "mcdonald's, McDonald’s", "loreal, L'Oréal"})
    void apostrophesNeedNotBeTyped(String query, String name) {
        PlaceSearchEngine shops = engineWith(List.of(place("a", "Pizza 4P's"), place("b", "McDonald’s"),
                place("c", "L'Oréal")));

        assertThat(search(shops, query, null, 5)).extracting(hit -> hit.place().name()).containsExactly(name);
    }

    @Test
    void rowsThatLookTheSameAreOneResult() {
        PlaceSearchEngine twins = engineWith(List.of(
                new Place("a", "Chợ Mới", Address.of("Phố Huế"), new GeoPoint(21, 105), Map.of()),
                new Place("b", "chợ  mới", Address.of("Phố Huế"), new GeoPoint(21.00001, 105), Map.of()),
                new Place("c", "Chợ Mới", Address.of("Phố Huế"), new GeoPoint(21.01, 105), Map.of()),
                new Place("d", "Chợ Mới", Address.of("Phố Tràng Tiền"), new GeoPoint(21, 105), Map.of())));

        assertThat(search(twins, "cho moi", null, 10))
                .extracting(hit -> hit.place().id())
                .containsExactly("a", "c", "d");
    }

    @Test
    void everyRowIsFoundFirstByItsOwnText() throws Exception {
        List<String> failures = new ArrayList<>();
        for (Place place : SampleData.load().places()) {
            String full = (place.name() + " " + place.address().text()).strip();
            for (String query : List.of(full, TextNormalizer.removeAccents(full), full.replace(BRAND, ""))) {
                List<Hit> hits = search(query, null, 1);
                if (hits.isEmpty() || !hits.getFirst().place().equals(place)) {
                    failures.add(query + " -> " + hits);
                }
            }
        }
        assertThat(failures).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "nhà thuốc hoa mai chợ phượng", "nha thuoc hoa mai cho phuong", "chợ phượng", "nhathuochoamai chophuong"})
    void thePlaceStaysInTheListWithEveryLetterThatIsTyped(String query) {
        for (int length = 1; length <= query.length(); length++) {
            assertThat(names(query.substring(0, length), null, 500)).as(query.substring(0, length)).contains("Chợ Phượng");
        }
    }

    @Test
    void emojiAreNotWords() {
        assertThat(search("💊 chợ 🏥 phượng 👍", null, 50)).isEqualTo(search("chợ phượng", null, 50));
        assertThat(search("💊", null, 50)).isEmpty();
    }

    @Test
    void equalPlacesDoNotMoveWhileTheUserGoesOnTyping() {
        List<String> whole = names("nha thuoc", null, 500);

        assertThat(whole).hasSizeGreaterThan(100);
        for (String typed : List.of("nha", "nha t", "nha th", "nhà th", "nha thuo", "nhathuoc")) {
            assertThat(names(typed, null, 500)).as(typed).startsWith(whole.subList(0, 20).toArray(String[]::new));
        }
    }

    @Test
    void rowsWithTheSameIdAreReturnedOnce() {
        assertThat(search("nhà thuốc hoa mai tòa s2", null, 50))
                .extracting(hit -> hit.place().id())
                .contains(engine.find(id("Chân Toà S207")).getFirst().id())
                .doesNotHaveDuplicates();
        assertThat(names("2sh08", null)).containsExactly("Cửa hàng 2SH08, Tòa S2 07");
    }

    @Test
    void payloadIsReturnedButNotSearched() throws Exception {
        PlaceSearchEngine small = engineWith(List.of(place("a", "Chợ Phượng")));

        assertThat(search(small, "cho ph", null, 5)).singleElement()
                .satisfies(hit -> assertThat(hit.place().payload()).containsEntry("Phone", "1900 6928"));
        assertThat(search(small, "1900", null, 5)).isEmpty();
    }

    @Test
    void equalMatchesKeepTheOrderOfTheFile() throws Exception {
        List<Place> same = IntStream.range(0, 300)
                .mapToObj(i -> new Place("id" + i, "Chợ Phượng", Address.of(""), new GeoPoint(20.9 + i * 0.001, 105.7),
                        Map.of()))
                .toList();

        assertThat(search(engineWith(same), "cho ph", null, 20))
                .extracting(hit -> hit.place().id())
                .containsExactlyElementsOf(IntStream.range(0, 20).mapToObj(i -> "id" + i).toList());
    }

    @ParameterizedTest
    @ValueSource(strings = {"nguyen van an", "nguyen", "le loi", "ben nghe", "quan 1", "ho chi minh", "tphcm"})
    void abbreviationsWithDotsAreFoundByTheirWords(String query) {
        Address address = SampleData.DIRECTORY.read("5 Đ.Lê Lợi, P.Bến Nghé, Q.1, TP.HCM", null, null, null);
        PlaceSearchEngine target =
                engineWith(List.of(new Place("a", "PK.BS.Nguyễn Văn An", address, new GeoPoint(10.7, 106.7), Map.of())));

        assertThat(search(target, query, null, 10)).hasSize(1);
    }

    @Test
    void removedPlacesNeverKeepTyposFromBeingCorrected() {
        List<Place> places = new ArrayList<>(List.of(place("x", "Nhathuoc Hung"), place("a", "Nhà Thuốc Hoa Mai"),
                place("b", "Nhà Thuốc An Khang")));
        IntStream.range(0, 10).forEach(i -> places.add(place("c" + i, "Chợ Số " + i)));
        PlaceSearchEngine target = engineWith(places);
        assertThat(search(target, "nhathuoc", null, 10)).extracting(hit -> hit.place().id()).containsExactly("x");

        target.remove(List.of("x"));

        assertThat(search(target, "nhathuoc", null, 10)).extracting(hit -> hit.place().id())
                .containsExactlyInAnyOrder("a", "b");
    }

    @Test
    void dataThatDoesNotFitInMemoryIsRefusedAndTheOldDataStays() {
        List<Place> places = IntStream.range(0, 100).mapToObj(i -> place("p" + i, "Chợ Số " + i)).toList();
        // Room for one set of these places, not for the old and a new one together.
        PlaceSearchEngine small = new PlaceSearchEngine(400_000);
        small.replace(places);
        List<Place> others = IntStream.range(0, 100).mapToObj(i -> place("q" + i, "Chợ Khác " + i)).toList();

        for (ThrowingCallable change : List.<ThrowingCallable>of(
                () -> small.replace(others), () -> small.upsert(others))) {
            assertThatThrownBy(change).isInstanceOfSatisfying(ApiException.class,
                    e -> assertThat(e.code()).isEqualTo(ErrorCode.DATA_TOO_LARGE));
        }
        assertThat(small.size()).isEqualTo(100);
        assertThat(small.find("p0")).hasSize(1);
        // Loading the same places again changes nothing, so it needs no memory.
        assertThat(small.replace(places).added()).isZero();
    }

    @Test
    void aLargeFileWithAFewChangesOnlyNeedsRoomForTheChanges() {
        List<Place> places = new ArrayList<>(IntStream.range(0, 100).mapToObj(i -> place("p" + i, "Chợ Số " + i))
                .toList());
        PlaceSearchEngine small = new PlaceSearchEngine(400_000);
        small.replace(places);
        places.set(7, place("p7", "Chợ Mới"));

        small.requireRoomToReplace(places);
        assertThat(small.replace(places)).isEqualTo(new PlaceSearchEngine.Change(100, 0, 1, 0));

        assertThatThrownBy(() -> small.requireRoomToReplace(IntStream.range(0, 100)
                .mapToObj(i -> place("q" + i, "Chợ Khác " + i)).toList())).isInstanceOf(ApiException.class);
    }

    @Test
    void everyColumnCountsForTheMemory() {
        Map<String, String> columns = IntStream.range(0, 200).boxed()
                .collect(Collectors.toMap(i -> "Column " + i, i -> "x"));
        List<Place> places = IntStream.range(0, 100)
                .mapToObj(i -> new Place("p" + i, "Chợ Số " + i, Address.of(""), new GeoPoint(10, 105), columns))
                .toList();

        assertThatThrownBy(() -> new PlaceSearchEngine(1_000_000).replace(places))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.DATA_TOO_LARGE));
    }

    @Test
    void placesThatAreThereAreNotKeptTwice() {
        Place place = place("a", "Chợ Mới");
        PlaceSearchEngine target = engineWith(List.of(place));
        Place other = place("a", "Chợ Cũ");

        assertThat(target.known(List.of(place("a", "Chợ Mới"), other)))
                .satisfiesExactly(known -> assertThat(known).isSameAs(place), known -> assertThat(known).isSameAs(other));
    }

    @Test
    void manyUpdatesDoNotSplitTheIndexIntoMoreAndMoreSegments() {
        PlaceSearchEngine target = engineWith(IntStream.range(0, 20_000)
                .mapToObj(i -> place("p" + i, "Chợ Số " + i)).toList());

        for (int round = 0; round < 12; round++) {
            int first = round;
            target.upsert(IntStream.range(0, 20_000 / 5)
                    .mapToObj(i -> place("p" + (i * 5 + first % 5), "Chợ Mới " + first + " Số " + i)).toList());
        }

        assertThat(target.size()).isEqualTo(20_000);
        assertThat(target.segments()).isLessThanOrEqualTo(6);
        PlaceSearchEngine fresh = engineWith(target.all());
        for (String query : List.of("chợ mới 11 số 77", "cho moi 8", "số 123")) {
            assertThat(search(target, query, null, 10)).extracting(hit -> hit.place().id())
                    .containsExactlyElementsOf(search(fresh, query, null, 10).stream()
                            .map(hit -> hit.place().id()).toList());
        }
    }

    @Test
    void allPlacesAreComparedByTheirAccents() {
        List<Place> places = IntStream.range(0, 180)
                .mapToObj(i -> place("id" + i, i == 3 ? "Chợ Phượng Số 1003" : "Chợ Phương Số " + (1_000 + i)))
                .toList();

        assertThat(search(engineWith(places), "chợ phượng", null, 5)).extracting(hit -> hit.place().id())
                .containsExactly("id3", "id0", "id1", "id2", "id4");
        assertThat(search(engineWith(IntStream.range(0, 180).mapToObj(i -> new Place("id" + i,
                i == 0 ? "Quán Hòa Phát" : "Quán Hoạ Phát", Address.of(""), new GeoPoint(20 + i / 100.0, 105),
                Map.of())).toList()), "quán hòa phát", null, 1_000))
                .as("the last ones are not the same name either")
                .filteredOn(hit -> hit.score().match() == Score.MatchType.EXACT).hasSize(1);
    }

    @Test
    void aPlaceThatLosesOneOfItsNamesIsNotRemoved() {
        PlaceSearchEngine other = engineWith(List.of(place("a", "Chợ Một"), place("a", "Chợ Hai"), place("a", "Chợ Ba"),
                place("b", "Chợ Bốn"), place("c", "Chợ Năm"), place("d", "Chợ Sáu")));

        assertThat(other.upsert(List.of(place("a", "Chợ Một")))).isEqualTo(new PlaceSearchEngine.Change(4, 0, 1, 0));
    }

    @ParameterizedTest
    @ValueSource(strings = {"cho p5", "cho p 5", "cho phuong 5", "CHO P.05"})
    void shortFormsAreFoundHoweverTheyAreWritten(String text) {
        PlaceSearchEngine other = engineWith(List.of(place("a", "Chợ P5"), place("b", "Chợ P6")));

        assertThat(search(other, text, null, 5).getFirst()).satisfies(hit -> {
            assertThat(hit.place().name()).isEqualTo("Chợ P5");
            assertThat(hit.score().match()).isEqualTo(Score.MatchType.EXACT);
        });
    }

    @Test
    void isEmptyUntilPlacesAreLoaded() {
        PlaceSearchEngine empty = new PlaceSearchEngine();

        assertThat(empty.size()).isZero();
        assertThat(search(empty, "cho", null, 5)).isEmpty();
    }

    @Test
    void loadingReplacesAllPlaces() throws Exception {
        PlaceSearchEngine other = engineWith(List.of(place("a", "Chợ Phượng"), place("b", "Chợ Cá")));
        other.replace(List.of(place("c", "Chợ Mới")));

        assertThat(other.size()).isEqualTo(1);
        assertThat(search(other, "cho", null, 5))
                .extracting(hit -> hit.place().id()).containsExactly("c");
    }

    @Test
    void unchangedPlacesAreNotCounted() {
        PlaceSearchEngine other = engineWith(List.of(place("a", "Chợ Phượng"), place("b", "Chợ Cá")));
        Instant before = other.status().updatedAt();

        assertThat(other.upsert(List.of(place("a", "Chợ Phượng"))))
                .isEqualTo(new PlaceSearchEngine.Change(2, 0, 0, 0));
        assertThat(other.status().updatedAt()).isEqualTo(before);
        assertThat(other.upsert(List.of(place("a", "Chợ Phượng"), place("b", "Chợ Mới"), place("c", "Chợ Lớn"))))
                .isEqualTo(new PlaceSearchEngine.Change(3, 1, 1, 0));
    }

    @Test
    void changesGiveTheSameResultsAsLoadingEverythingAgain() {
        int count = 3 * PlaceSearchEngine.MIN_SEGMENT_SIZE;
        List<Place> places = IntStream.range(0, count)
                .mapToObj(i -> place("p" + i, "Chợ " + i + " Phố " + (i % 97)))
                .toList();
        List<Place> updates = List.of(place("p5", "Chợ Mới Phố 1"), place("p9000", "Chợ Mới Phố 2"),
                place("p20000", "Chợ Mới Phố 3"), place("n1", "Chợ Mới Phố 4"), place("n1", "Chợ Mới Phố 5"));
        // More than half of the first segment, which is then rebuilt, and some places of the others.
        List<String> removed = IntStream.range(0, count).filter(i -> i < 5_000 || i % 1_000 == 7)
                .mapToObj(i -> "p" + i).toList();
        PlaceSearchEngine changed = engineWith(places);

        assertThat(changed.upsert(updates)).isEqualTo(new PlaceSearchEngine.Change(count + 2, 2, 3, 0));
        assertThat(changed.remove(removed).removed()).isEqualTo(removed.size());
        assertThat(changed.remove(List.of("unknown")).removed()).isZero();

        List<Place> expected = new ArrayList<>(places.stream()
                .filter(place -> !removed.contains(place.id()) && updates.stream().noneMatch(u -> u.id().equals(place.id())))
                .toList());
        expected.addAll(updates.stream().filter(place -> !removed.contains(place.id())).toList());
        PlaceSearchEngine fresh = engineWith(expected);
        assertThat(changed.size()).isEqualTo(expected.size());
        assertThat(changed.find("n1")).extracting(Place::name).containsExactly("Chợ Mới Phố 4", "Chợ Mới Phố 5");
        assertThat(changed.find("p3")).isEmpty();
        // Fewer matches than the candidates of a search, whose choice by BM25 still counts removed places.
        for (String query : List.of("cho moi", "cho 9001", "cho 2000", "cho 12345", "cho 5007", "cho 5008 pho")) {
            assertThat(search(changed, query, null, 1_000)).as(query).extracting(hit -> hit.place().name())
                    .containsExactlyInAnyOrderElementsOf(search(fresh, query, null, 1_000).stream()
                            .map(hit -> hit.place().name()).toList());
        }
    }

    @Test
    void searchesDuringALoadNeverMixOldAndNewPlaces() throws Exception {
        List<Place> small = List.of(place("old", "Chợ Phượng"));
        List<Place> large = IntStream.range(0, 500).mapToObj(i -> place("new" + i, "Chợ " + i)).toList();
        PlaceSearchEngine other = engineWith(small);
        CompletableFuture<Void> loads = CompletableFuture.runAsync(() -> {
            for (int i = 0; i < 20; i++) {
                other.replace(i % 2 == 0 ? large : small);
            }
        });

        do {
            List<String> ids = search(other, "cho", null, 50).stream()
                    .map(hit -> hit.place().id().substring(0, 3))
                    .toList();
            assertThat(ids).isIn(List.of("old"), Collections.nCopies(50, "new"));
        } while (!loads.isDone());
        loads.join();
    }

    @Test
    void nearbyPlacesRankHigherWhenTextIsEquallyRelevant() {
        GeoPoint dongPhu = search("tdp 10 dong phu", null, 1).getFirst().place().point();

        List<Hit> hits = search("tdp", dongPhu, 50).stream()
                .filter(hit -> hit.score().match() == Score.MatchType.NAME)
                .toList();

        assertThat(hits.getFirst().place().name()).contains("TDP 10 Đông Phú");
        assertThat(hits.getFirst().distanceKm()).isZero();
        assertThat(hits.getLast().distanceKm()).isGreaterThan(100);
    }

    @Test
    void distanceDoesNotBeatAnExactTextMatch() {
        assertThat(names("chợ phượng", new GeoPoint(9.04, 104.83))).first().isEqualTo("Chợ Phượng");
    }

    @Test
    void nearestPlaceIsFoundAmongThousandsOfMatches() throws Exception {
        List<Place> places = IntStream.range(0, 3000)
                .mapToObj(i -> new Place("id" + i, "Chợ " + i, Address.of(""), new GeoPoint(9 + i * 0.004, 105.7), Map.of()))
                .toList();

        assertThat(search(engineWith(places), "cho", places.get(2900).point(), 3))
                .extracting(hit -> hit.place().id())
                .containsExactly("id2900", "id2899", "id2901");
    }

    @Test
    void placesOfAnotherCityAreLeftOutAndUnknownOnesStay() throws Exception {
        PlaceSearchEngine cities = engineWith(List.of(
                new Place("other", "Chợ Cá", in(1, ""), new GeoPoint(20.9, 105.7), Map.of()),
                new Place("unknown", "Chợ Cá", Address.of(""), new GeoPoint(20.91, 105.7), Map.of()),
                new Place("wanted", "Chợ Cá", in(12, ""), new GeoPoint(20.92, 105.7), Map.of())));
        SearchCriteria inCity = new SearchCriteria(
                TextNormalizer.words("cho ca"), List.of(), null, province(12), properties.weights());

        List<Hit> hits = cities.search(inCity, null).hits();

        assertThat(hits).extracting(hit -> hit.place().id()).containsExactly("wanted", "unknown");
        assertThat(hits).extracting(hit -> hit.score().signals().region()).containsExactly(1.0, 0.0);
    }

    @Test
    void wantedPlacesAreFoundBehindThousandsOfOthers() throws Exception {
        List<Place> places = new ArrayList<>();
        for (int i = 0; i < 3000; i++) {
            places.add(new Place("a" + i, "Chợ", in(1, "Phố " + i),
                    new GeoPoint(21, 105.8), Map.of()));
        }
        places.add(new Place("wanted", "Xóm Củi và khu chợ đêm ven sông", in(12, "Đường số 5"),
                new GeoPoint(10.77, 106.69), Map.of()));
        PlaceSearchEngine large = engineWith(places);
        List<String> words = TextNormalizer.words("cho");

        assertThat(large.search(new SearchCriteria(words, List.of(), null, province(12), properties.weights()),
                null).hits()).extracting(hit -> hit.place().id()).containsExactly("wanted");
        assertThat(large.search(new SearchCriteria(words, List.of(), null, AdminAreas.UNKNOWN, properties.weights()),
                new Circle(new GeoPoint(10.77, 106.69), 5)).hits())
                .extracting(hit -> hit.place().id()).containsExactly("wanted");
        assertThat(large.search(new SearchCriteria(words, List.of(), null, province(Integer.MAX_VALUE),
                properties.weights()), null).hits()).isEmpty();
    }

    /**
     * The nearest places have only one of the words, and places far away with both have shorter names. Taking the
     * candidates of any word would find neither of them the one place nearby that has both.
     */
    @Test
    void aNearbyPlaceWithAllWordsIsFoundBehindThousandsWithOne() {
        List<Place> places = new ArrayList<>();
        for (int i = 0; i < 1000; i++) {
            places.add(place("cho" + i, "Chợ " + i));
        }
        for (int i = 0; i < 300; i++) {
            places.add(new Place("far" + i, "Chợ Đêm " + i, Address.of(""), new GeoPoint(10.5, 106.5), Map.of()));
        }
        places.add(new Place("near", "Khu chợ đêm bên bờ sông của làng", Address.of(""),
                new GeoPoint(20.95, 105.7), Map.of()));

        assertThat(search(engineWith(places), "cho dem", new GeoPoint(20.9, 105.7), 1))
                .extracting(hit -> hit.place().id()).containsExactly("near");
    }

    /** More words start with "x" than a prefix query expands to, and they are more common than "xuyên". */
    @Test
    void aShortStartFindsRareWordsToo() throws Exception {
        List<Place> places = new ArrayList<>();
        for (int i = 0; i < 200; i++) {
            String word = "x" + (char) ('a' + i % 26) + (char) ('a' + i / 26);
            places.add(place("a" + i, "Quán " + word));
            places.add(place("b" + i, "Quán " + word));
        }
        places.add(place("rare", "Quán Xuyên"));
        List<PlaceText> texts = places.stream().map(place -> PlaceText.of(place.name(), "")).toList();
        KeywordIndex index = new KeywordIndex(List.of(KeywordIndex.build(places, texts)),
                Collections.singletonList(null));
        SearchCriteria criteria = SearchCriteria.of("x", null, AdminAreas.UNKNOWN, properties.weights());

        assertThat(index.search(criteria, null, null, 1000).places()).contains(400);
    }

    @Test
    void placesInTheWantedProvinceComeBeforeThoseWithoutAnAddress() {
        List<Place> places = new ArrayList<>(IntStream.range(0, 500)
                .mapToObj(i -> place("unknown" + i, "Chợ " + i))
                .toList());
        places.add(new Place("wanted", "Chợ Đầm Sen nằm trên đường Số 5", in(12, "Phường 3, Quận 11"),
                new GeoPoint(10.77, 106.69), Map.of()));
        SearchCriteria inProvince = new SearchCriteria(
                TextNormalizer.words("cho"), List.of(), null, province(12), properties.weights());

        assertThat(engineWith(places).search(inProvince, null).hits().getFirst().place().id()).isEqualTo("wanted");
    }

    @Test
    void placesThatMissWordsAreOnlyShownWithoutBetterOnes() {
        assertThat(search("tran phu", null, 50)).isNotEmpty()
                .allSatisfy(hit -> assertThat(hit.score().match()).isNotEqualTo(Score.MatchType.PARTIAL));
        assertThat(search("cho phuong xyzxyz", null, 50)).isNotEmpty()
                .allSatisfy(hit -> assertThat(hit.score().match()).isEqualTo(Score.MatchType.PARTIAL));
    }

    @Test
    void wordWeightsAreThoseOfASearch() {
        SearchCriteria criteria = new SearchCriteria(
                TextNormalizer.words("cho phuong"), List.of(), null, AdminAreas.UNKNOWN, properties.weights());

        assertThat(engine.wordWeights(criteria)).isEqualTo(engine.search(criteria, null).wordWeights());
        assertThat(new PlaceSearchEngine().wordWeights(criteria)).containsExactly(1, 1);
    }

    @Test
    void genericQueryReturnsAsManyAsAllowed() {
        assertThat(search("nhà thuốc hoa mai", new GeoPoint(21.0, 105.8), 50)).hasSize(50);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "!!! ---", "\u001e\u001f", "zzzzqqqq", "hoa mai zzzzqqqq", "tl999999"})
    void returnsNothingWhenNothingMatches(String query) {
        assertThat(search(query, null, 10)).isEmpty();
    }

    @Test
    void survivesLongQueriesFullOfTypos() {
        search(String.join(" ", Collections.nCopies(40, "phuoq")), null, 10);
        search("a ".repeat(100), null, 10);
        search("a".repeat(200), null, 10);
    }

    @Test
    void scoresAreOrderedAndBounded() {
        List<Hit> hits = search("thửa đất bản đồ", new GeoPoint(10.0, 105.7), 50);

        assertThat(hits).hasSizeGreaterThan(10);
        assertThat(hits).extracting(Hit::score).isSorted();
        assertThat(hits).allSatisfy(hit -> assertThat(hit.score().value()).isBetween(0.0, 1.0));
    }
}
