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
import java.util.stream.Stream;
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
        return place(id, name, "");
    }

    private static Place place(String id, String name, String address) {
        return new Place(id, name, Address.of(address), new GeoPoint(20.9, 105.7), Map.of("Id", id, "Phone", "1900 6928"));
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
            "chợ phượng                          | Chợ Phượng Vĩ",
            "CHO PHUO                            | Chợ Phượng Vĩ",
            "phượng chợ                          | Chợ Phượng Vĩ",
            "nhà thuốc chợ phượng                | Chợ Phượng Vĩ",
            "nha thuoc hoa mai cho phuong        | Chợ Phượng Vĩ",
            "cho phuogn                          | Chợ Phượng Vĩ",
            "chợ phượng vĩ hà nội                | Chợ Phượng Vĩ",
            "le quang dinh binh thanh            | 31-31A-33",
            "bình minh                           | Bình Minh",
            "ngã ba                              | Ngã Ba",
            "tl928                               | 43 TL928",
            "ct2c thien nga                      | Tòa Nhà CT2C KĐT  Hồ Thiên Nga",
            "nhà thuốc hoa mai cây bàng hưng yên | Ngã Ba Cây Bàng",
            "+chợ* AND (phượng)~ :/\\           | Chợ Phượng Vĩ",
            "chợ chợ phượng phượng               | Chợ Phượng Vĩ",
            "💊 chợ 🏥 phượng                    | Chợ Phượng Vĩ",
            "chophuong                           | Chợ Phượng Vĩ",
            "chophu                              | Chợ Phượng Vĩ",
            "nhathuochoamai chophuong            | Chợ Phượng Vĩ",
            "tdp8                                | TDP 8",
            "km34                                | KM 34",
            "KM  34,                             | KM 34",
    })
    void ranksTheExpectedPlaceFirst(String query, String expected) {
        assertThat(names(query, null)).first().isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"hà", "hạ", "chợ", "ngã tư", "thửa đất", "đường tỉnh", "toà nhà", "Quốc Lộ 19", "bình mi",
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
    @CsvSource({"7ts, Pizza 7T's", "mcsaomais, McSaomai’s", "mcsaomai's, McSaomai’s", "loretal, L'Orétal"})
    void apostrophesNeedNotBeTyped(String query, String name) {
        PlaceSearchEngine shops = engineWith(List.of(place("a", "Pizza 7T's"), place("b", "McSaomai’s"),
                place("c", "L'Orétal")));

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
            assertThat(names(query.substring(0, length), null, 500)).as(query.substring(0, length)).contains("Chợ Phượng Vĩ");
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
        assertThat(search("nhà thuốc hoa mai tòa b3", null, 50))
                .extracting(hit -> hit.place().id())
                .contains(engine.find(id("Sảnh Toà B305")).getFirst().id())
                .doesNotHaveDuplicates();
        assertThat(names("3bh11", null)).containsExactly("Gian hàng 3BH11, Tòa B3 05");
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
        List<Place> places = new ArrayList<>(List.of(place("x", "Nhà Phuing"), place("a", "Nhà Thuốc Phương"),
                place("b", "Nhà Thuốc Phượng")));
        IntStream.range(0, 10).forEach(i -> places.add(place("c" + i, "Chợ Số " + i)));
        PlaceSearchEngine target = engineWith(places);
        assertThat(search(target, "phuing", null, 10)).extracting(hit -> hit.place().id()).containsExactly("x");

        target.remove(List.of("x"));

        assertThat(search(target, "phuing", null, 10)).extracting(hit -> hit.place().id())
                .containsExactlyInAnyOrder("a", "b");
    }

    @ParameterizedTest
    @CsvSource({"nhà thuốc greenmed, Greenmed, Nhà Thuốc", "nha thuoc grenmed, Greenmed, Nhà Thuốc",
            "cây xăng petromai quận 5, Petromai, Cây Xăng", "khách sạn mường hoa, Mường Hoa, Khách Sạn"})
    void aBrandIsFoundAmongManyPlacesOfTheTypedKind(String query, String brand, String kind) {
        List<Place> places = IntStream.range(0, 400).boxed().flatMap(i -> Stream.of(
                place("k" + i, kind + " Hoa Mai " + i, i + " Lê Lợi, Quận 5"),
                place("b" + i, brand + " " + i, i + " Trần Phú, Quận 5"))).toList();

        assertThat(search(engineWith(places), query, null, 10)).hasSize(10)
                .allSatisfy(hit -> assertThat(hit.place().name()).startsWith(brand));
    }

    @ParameterizedTest
    @CsvSource({"zenmart, Zen Mart, ZenMart", "loopmar, Lo.opmart, Loopmart", "hb24, HB 24, HB24",
            "orbitk, Orbit K, OrbitK"})
    void aBrandIsFoundInEachOfItsSpellings(String query, String apart, String together) {
        List<Place> places = List.of(place("a", apart + " Lê Lợi"), place("b", together + " Trần Phú"),
                place("c", "Chợ Cá"));

        assertThat(search(engineWith(places), query, null, 10)).extracting(hit -> hit.place().id())
                .containsExactlyInAnyOrder("a", "b");
    }

    @Test
    void anotherWordIsNoSpellingOfAWord() {
        PlaceSearchEngine target = engineWith(List.of(place("a", "Quán Tuấn"), place("b", "Quán Tú An"),
                place("c", "Kho 471A"), place("d", "Đại Lợi 471 A")));

        assertThat(search(target, "tuan", null, 10)).extracting(hit -> hit.place().id()).containsExactly("a");
        assertThat(search(target, "471a", null, 10)).extracting(hit -> hit.place().id()).containsExactly("c");
    }

    @Test
    void aTypingErrorIsNoReasonForAnotherNameNextToTheUser() {
        List<Place> places = Stream.of("Hưng Phú", "Thịnh Phát", "Minh Tâm", "Hưng Thịnh").map(name -> new Place(name,
                "Nhà Thuốc " + name, Address.of(""), name.equals("Hưng Thịnh") ? new GeoPoint(16.07, 108.22)
                        : new GeoPoint(10.77, 106.69), Map.of())).toList();
        PlaceSearchEngine target = engineWith(places);
        GeoPoint user = new GeoPoint(10.77, 106.694);

        assertThat(search(target, "nha thuoc hugn thinh", user, 10).getFirst().place().id()).isEqualTo("Hưng Thịnh");
        assertThat(search(target, "nha thuoc hugn", user, 10).getFirst().place().id()).isEqualTo("Hưng Phú");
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

    @ParameterizedTest
    @ValueSource(strings = {"q5", "Q.5", "quan 5", "Quận 5", "quận 05"})
    void aNumberedDistrictIsNotAnyPlaceWithTheseWords(String text) {
        List<Place> places = new ArrayList<>(IntStream.range(0, 500)
                .mapToObj(i -> new Place("shop" + i, "Quán Ăn " + i + " Lê Lợi 5", Address.of(i + " Lê Lợi, Quận 8"),
                        new GeoPoint(10, 105), Map.of())).toList());
        places.add(new Place("in5", "Tiệm Bánh", Address.of("12 Trần Phú, Phường 8, Quận 5"),
                new GeoPoint(20, 105), Map.of()));
        places.add(new Place("in5too", "Quán Ăn 58 Điện Biên Phủ", Address.of("58 Điện Biên Phủ, Quận 5"),
                new GeoPoint(20, 105), Map.of()));
        places.add(new Place("in50", "Tiệm Bánh", Address.of("Quận 50"), new GeoPoint(20, 105), Map.of()));

        assertThat(search(engineWith(places), text, null, 5)).extracting(hit -> hit.place().id())
                .as("50 can still be what is being typed").containsExactlyInAnyOrder("in5", "in5too", "in50");
        assertThat(search(engineWith(places), text, null, 5)).extracting(hit -> hit.score().match())
                .as("the number of the house is not that of the district").containsOnly(Score.MatchType.FULL);
    }

    @Test
    void wordsThatOnlyLookLikeAUnitAreNotOne() {
        PlaceSearchEngine other = engineWith(List.of(place("a", "Quán Ăn 5 Hoàng Diệu"), place("b", "Quận 5")));

        assertThat(search(other, "quán 5", null, 5).getFirst().score().match()).isEqualTo(Score.MatchType.NAME);
        assertThat(search(other, "quán 5", null, 5)).extracting(hit -> hit.place().id()).contains("a");
        assertThat(search(other, "quán ăn 5", null, 5)).extracting(hit -> hit.place().id()).containsExactly("a");
    }

    @ParameterizedTest
    @ValueSource(strings = {"cafe sáng", "cà phê sáng", "ca phe sang", "coffee sang", "caphe sang", "CAFÉ Sáng"})
    void coffeeIsFoundHoweverItIsWritten(String text) {
        PlaceSearchEngine other = engineWith(List.of(place("a", "Cafe Sáng"), place("b", "Cà Phê Sáng"),
                place("c", "Sáng Coffee"), place("d", "Quán Ăn Sáng")));

        assertThat(search(other, text, null, 5)).extracting(hit -> hit.place().id())
                .containsExactlyInAnyOrder("a", "b", "c");
    }

    @Test
    void coffeeIsFoundAtEveryLetter() {
        PlaceSearchEngine other = engineWith(List.of(place("a", "The Coffee Garden"), place("b", "Cafe Sáng")));

        for (String text : List.of("the c", "the co", "the cof", "the coff", "the coffe", "the coffee", "the coffee h")) {
            assertThat(search(other, text, null, 5)).as(text).extracting(hit -> hit.place().id()).contains("a");
        }
        for (String text : List.of("c", "ca", "caf", "cafe", "cafe s")) {
            assertThat(search(other, text, null, 5)).as(text).extracting(hit -> hit.place().id()).contains("b");
        }
    }

    /** Compared in one spelling, but still found as they are written: joined, unfinished and with a typing error. */
    @ParameterizedTest
    @CsvSource({
            "thecoffeegarden, coffee", "coffeegarden, coffee", "the cofee garden, coffee", "moonlake co, moonlake",
            "moonlakecoffee, moonlake", "moonlake ca phe, moonlake", "bvchoray, hospital", "benhvienchoray, hospital",
            "bv cho ray, hospital", "dh409, road", "dh 409, road", "ĐH.409, road", "thp nguyen du, school",
            "thpt nguyen du, school", "truong trung hoc pho thong nguyen du, school", "ubn quan 1, office",
    })
    void otherSpellingsAreFoundAsTheyAreWrittenToo(String text, String expected) {
        PlaceSearchEngine other = engineWith(List.of(place("coffee", "The Coffee Garden"),
                place("moonlake", "Moonlake Coffee"), place("hospital", "BV Chợ Rẫy"),
                new Place("road", "Tạp Hoá Bình Dương", Address.of("12 ĐH.409, Bình Dương"), new GeoPoint(10, 105), Map.of()),
                place("school", "Trường THPT Nguyễn Du"), place("office", "UBND Quận 1")));

        assertThat(search(other, text, null, 5).getFirst().place().id()).isEqualTo(expected);
        assertThat(search(other, "đại học bình dương", null, 5)).as("a road is no university")
                .extracting(hit -> hit.score().match()).doesNotContain(Score.MatchType.FULL);
    }

    @ParameterizedTest
    @CsvSource({"lê văn sĩ, sy", "le van si, sy", "lê văn sỹ, sy", "lê quí đôn, quy", "le qui don, quy", "bác sỹ minh, si",
            "bac sy minh, si", "my, my", "mytel, mytel"})
    void iAndYAreTheSameWhereBothAreRight(String text, String expected) {
        PlaceSearchEngine other = engineWith(List.of(place("viet", "Moonlake Lê Văn Việt"),
                place("sy", "Moonlake Lê Văn Sỹ"), place("quy", "THPT Lê Quý Đôn"), place("don", "Quán Quả Lê Đôn"),
                place("si", "Phòng Khám Bác Sĩ Minh"), place("mytel", "Cửa Hàng Mytel"), place("my", "Tiệm Áo Dài Mỹ")));

        Hit first = search(other, text, null, 5).getFirst();

        assertThat(first.place().id()).isEqualTo(expected);
        assertThat(first.score().match()).isEqualTo(Score.MatchType.NAME);
    }

    @Test
    void iInsteadOfYIsNoOtherAccent() {
        PlaceSearchEngine other = engineWith(List.of(place("other", "Bác Si Minh"), place("sy", "Bác Sỹ Minh")));

        assertThat(search(other, "bác sĩ minh", null, 5)).extracting(hit -> hit.place().id())
                .containsExactly("sy", "other");
    }

    @ParameterizedTest
    @ValueSource(strings = {"cửa hàng Q. Bình Thạnh", "cua hang q binh thanh", "cửa hàng quận Bình Thạnh"})
    void districtsWithANameAreFoundHoweverTheyAreWritten(String text) {
        PlaceSearchEngine other = engineWith(List.of(
                new Place("short", "Cửa Hàng A", Address.of("1 Lê Quang Định, Q. Bình Thạnh"), new GeoPoint(10, 105), Map.of()),
                new Place("long", "Cửa Hàng B", Address.of("2 Lê Quang Định, Quận Bình Thạnh"), new GeoPoint(10, 105),
                        Map.of())));

        assertThat(search(other, text, null, 5)).extracting(hit -> hit.score().match())
                .containsExactly(Score.MatchType.FULL, Score.MatchType.FULL);
    }

    /** "phuong 12" is not Phường 12 here: the name ends with the one, the address starts with the other. */
    @Test
    void aNameAndTheHouseNumberAfterItAreNoDistrict() {
        PlaceSearchEngine other = engineWith(List.of(
                new Place("a", "Nhà Thuốc Kim Phượng", Address.of("12 Nguyễn Trãi"), new GeoPoint(10, 105), Map.of()),
                new Place("b", "Nhà Thuốc Kim", Address.of("5 Nguyễn Trãi, Phường 12"), new GeoPoint(10, 105), Map.of())));

        assertThat(search(other, "nha thuoc kim phuong 12 nguyen trai", null, 5).getFirst()).satisfies(hit -> {
            assertThat(hit.place().id()).isEqualTo("a");
            assertThat(hit.score().match()).isEqualTo(Score.MatchType.EXACT);
        });
    }

    @Test
    void aTypingErrorThatIsAnotherWordIsStillCorrected() {
        List<Place> places = new ArrayList<>();
        for (int i = 0; i < 300; i++) {
            places.add(place("do" + i, "Tiệm Bánh Đông Đô", i + " Trần Phú"));
            places.add(place("tuan" + i, "Tiệm Bánh Anh Tuấn", i + " Trần Phú"));
        }
        places.add(place("a", "Tiệm Bánh Ánh Dương", "7 Trần Phú"));

        assertThat(search(engineWith(places), "tiem banh anh dong", null, 5).getFirst().place().id()).isEqualTo("a");
    }

    @Test
    void theOrderOfTheWordsCountsAlsoWithATypingError() {
        PlaceSearchEngine places = engineWith(List.of(place("1", "Lan Hoa Cường", "5 Sen Hồng"),
                place("2", "Quán Hoa Hồng Lan")));

        assertThat(search(places, "hoa hongg lan", null, 5)).extracting(hit -> hit.place().id()).containsExactly("2", "1");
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
        GeoPoint huongDuong = search("tdp huong duong", null, 1).getFirst().place().point();

        List<Hit> hits = search("tdp", huongDuong, 50).stream()
                .filter(hit -> hit.score().match() == Score.MatchType.NAME)
                .toList();

        assertThat(hits.getFirst().place().name()).contains("TDP Hướng Dương");
        assertThat(hits.getFirst().distanceKm()).isZero();
        assertThat(hits.getLast().distanceKm()).isGreaterThan(100);
    }

    @Test
    void distanceDoesNotBeatAnExactTextMatch() {
        assertThat(names("chợ phượng", new GeoPoint(9.04, 104.83))).first().isEqualTo("Chợ Phượng Vĩ");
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
                TextNormalizer.words("cho ca"), List.of(), List.of(), List.of(), "", null, province(12), properties.weights());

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

        assertThat(large.search(new SearchCriteria(words, List.of(), List.of(), List.of(), "", null, province(12),
                properties.weights()),
                null).hits()).extracting(hit -> hit.place().id()).containsExactly("wanted");
        assertThat(large.search(new SearchCriteria(words, List.of(), List.of(), List.of(), "", null, AdminAreas.UNKNOWN,
                properties.weights()),
                new Circle(new GeoPoint(10.77, 106.69), 5)).hits())
                .extracting(hit -> hit.place().id()).containsExactly("wanted");
        assertThat(large.search(new SearchCriteria(words, List.of(), List.of(), List.of(), "", null, province(Integer.MAX_VALUE),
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
        List<PlaceText> texts = places.stream().map(place -> PlaceText.of(place.name(), "", "")).toList();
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
                TextNormalizer.words("cho"), List.of(), List.of(), List.of(), "", null, province(12), properties.weights());

        assertThat(engineWith(places).search(inProvince, null).hits().getFirst().place().id()).isEqualTo("wanted");
    }

    @Test
    void placesThatMissWordsAreOnlyShownWithoutBetterOnes() {
        assertThat(search("tran phu", null, 50)).isNotEmpty()
                .allSatisfy(hit -> assertThat(hit.score().match()).isNotEqualTo(Score.MatchType.PARTIAL));
        assertThat(search("cho phuong xyzxyz", null, 50)).isNotEmpty()
                .allSatisfy(hit -> assertThat(hit.score().match()).isEqualTo(Score.MatchType.PARTIAL));
    }

    /** The words for the kind are rare here, and the brand is not. */
    @ParameterizedTest
    @CsvSource({"nhà thuốc greenmed, Greenmed Lê Lợi", "nha thuoc gree, Greenmed Lê Lợi",
            "nhà thuốc tây greenmed lê lợi, Greenmed Lê Lợi", "nhà thuốc greenmed 12 lê lợi, Greenmed Lê Lợi",
            "hiệu thuốc hoa mai, Nhà Thuốc Hoa Mai", "cửa hàng tiện lợi hb 24, HB24 Lê Lợi",
            "siêu thị zenmart, Cửa Hàng ZenMart", "siêu thị zen mart, Cửa Hàng ZenMart", "nhà thuốc hoamai, Hoa Mai Lê Lợi",
            "tiệm hoa mai, Hoa Mai Lê Lợi", "trung tâm thương mại vincom, Vincom Đồng Khởi",
            "nhà thuốc tây sao mai, Nhà Thuốc ABC Sao Mai", "nhà thuốc tây greenmed, Greenmed Lê Lợi", "cửa hàng cô ba, Tạp Hóa Cô Ba",
            "nhà thuốc hoa mai, Tiệm Thuốc Hoa Mai", "công ty tnhh hoa mai, Hoa Mai", "hiệu sách hoa mai, Nhà Sách Hoa Mai",
            "siêu thị nhà sách hoa mai, Nhà Sách Hoa Mai"})
    void theKindOfABusinessCanBeTypedBeforeItsName(String query, String name) {
        for (int shops : new int[] {1, 20}) {
            PlaceSearchEngine chain = engineWith(IntStream.range(0, shops)
                    .mapToObj(i -> place("s" + i, name, "12 Lê Lợi")).toList());
            assertThat(search(chain, query, null, 50)).as("%d shops", shops).isNotEmpty().allSatisfy(hit -> {
                assertThat(hit.score().match()).isEqualTo(Score.MatchType.FULL);
                assertThat(hit.score().value()).as("not all was found").isLessThan(1);
            });
        }
    }

    @Test
    void placesWithTheTypedKindComeFirst() {
        PlaceSearchEngine places = engineWith(List.of(place("other", "Hoa Mai"), place("branch", "Hoa Mai Lê Lợi"),
                place("hospital", "Bệnh Viện Đa Khoa Hoa Mai"), place("hotel", "Khách Sạn Hoa Mai"),
                place("clinic", "Hoa Mai Lê Lợi Bệnh Viện")));

        assertThat(search(places, "bệnh viện hoa mai", null, 10)).extracting(hit -> hit.place().id())
                .containsExactly("hospital", "clinic", "other", "branch");
    }

    /** "Quận" is no "Quán", and "Nha Trang" no "Nhà Thuốc". */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "hiệu thuốc quận 5                | pharmacy",
            "nha thuoc tay q5                 | pharmacy",
            "hiệu thuốc quận bình thạnh       |",
            "hiệu thuốc thành phố hồ chí minh | pharmacy",
            "khách sạn quận 5                 |",
            "khách sạn quận                   |",
            "khách sạn phố huế                |",
            "siêu thị quận 5                  | shop",
            "cây xăng nha trang               |"})
    void aKindAndAnAreaFindOnlyPlacesOfThatKind(String query, String id) {
        String address = "12 Trần Phú, Phường 4, Quận 5, Thành phố Hồ Chí Minh";
        PlaceSearchEngine places = engineWith(List.of(
                place("restaurant", "Quán Ăn Bình An", address), place("pharmacy", "Nhà Thuốc Hoa Mai", address),
                place("noodles", "Phở Hòa", address), place("phone", "Thanh Bình Mobile", address),
                place("shop", "Siêu Thị Hoa Mai", address), place("repair", "Tiệm Sửa Xe Hoa Mai", address),
                place("other", "Nhà Thuốc Hoa Mai", "12 Trần Phú, Thành phố Nha Trang, Tỉnh Khánh Hòa")));

        List<Hit> complete = search(places, query, null, 10).stream()
                .filter(hit -> hit.score().match() != Score.MatchType.PARTIAL).toList();
        assertThat(complete).extracting(hit -> hit.place().id()).isEqualTo(id == null ? List.of() : List.of(id));
    }

    /** "Hải Đăng" is not the start of "Hải Châu". */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "khách sạn hải châu         |",        "siêu thị hải châu         | mini",
            "khách sạn novotel hải châu | novotel", "siêu thị hải vân đà nẵng  | shop",
            "khách sạn mộc hải châu     | one",     "cửa hàng tiện lợi phú quí hải châu | mini"})
    void aPlaceNamedOnlyLikeTheFirstWordOfAnAreaIsAnotherPlace(String query, String id) {
        String address = "8 Trần Phú, Phường Hải Châu, Thành phố Đà Nẵng";
        PlaceSearchEngine places = engineWith(List.of(place("phone", "Hải Đăng Store", address),
                place("novotel", "Novotel", address), place("shop", "Cửa Hàng Hải Vân", address),
                place("mini", "Siêu Thị Mini Phú Quý", address), place("one", "Mộc", address)));

        List<Hit> complete = search(places, query, null, 10).stream()
                .filter(hit -> hit.score().match() != Score.MatchType.PARTIAL).toList();
        assertThat(complete).extracting(hit -> hit.place().id()).isEqualTo(id == null ? List.of() : List.of(id));
    }

    @Test
    void aWordOfTheKindCanAlsoBelongToTheArea() {
        PlaceSearchEngine places = engineWith(List.of(place("name", "Nhà Thuốc Sơn Hà", "9 Thái Hà, Quận Đống Đa"),
                place("street", "Nhà Thuốc Hoa Mai", "120 Tây Sơn, Quận Đống Đa")));

        assertThat(search(places, "nhà thuốc tây sơn", null, 10)).extracting(hit -> hit.place().id())
                .containsExactly("street");
        assertThat(search(places, "nhà thuốc tây sơn hà", null, 10)).first().extracting(hit -> hit.place().id())
                .isEqualTo("name");
    }

    @Test
    void aWordOfTheKindInTheAddressDoesNotMakeAPlaceWorse() {
        GeoPoint near = new GeoPoint(21.06, 105.81);
        PlaceSearchEngine places = engineWith(List.of(
                new Place("far", "Nhà Thuốc Hoa Mai", Address.of("9 Kim Mã"), new GeoPoint(21.03, 105.82), Map.of()),
                new Place("near", "Nhà Thuốc Hoa Mai", Address.of("35 Xuân La, Quận Tây Hồ"), near, Map.of())));

        assertThat(search(places, "nhà thuốc tây hoa mai", near, 10)).extracting(hit -> hit.place().id())
                .containsExactly("near", "far");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"nhà thuốc | near far", "hiệu thuốc | near far", "nha thuoc tay | near far",
            "cây xăng | petrol", "cửa hàng xăng dầu | petrol", "siêu thị | ''"})
    void theKindAloneFindsPlacesWithAnotherWordForIt(String query, String ids) {
        GeoPoint focus = new GeoPoint(10.78, 106.70);
        PlaceSearchEngine places = engineWith(List.of(
                new Place("far", "Nhà Thuốc An Tâm", Address.of("9 Ung Văn Khiêm, Phường Thạnh Mỹ Tây"),
                        new GeoPoint(10.80, 106.72), Map.of()),
                new Place("near", "Nhà Thuốc An Tâm", Address.of("12 Lê Lợi"), focus, Map.of()),
                place("petrol", "Trạm Xăng Mai Lan"), place("shop", "Cửa Hàng Cây Đa")));

        assertThat(search(places, query, focus, 10)).extracting(hit -> hit.place().id())
                .containsExactlyElementsOf(ids.isEmpty() ? List.of() : List.of(ids.split(" ")));
    }

    @Test
    void placesOfTheTypedKindComeBeforeThoseNamedLikeTheArea() {
        String address = "12 Trần Phú, Phường Hải Châu, Thành phố Đà Nẵng";
        PlaceSearchEngine places = engineWith(List.of(place("motor", "Đà Nẵng Motor", address),
                place("hotel", "Khách Sạn Mường Hoa", address)));

        assertThat(search(places, "khách sạn đà nẵng", null, 10)).extracting(hit -> hit.place().id())
                .containsExactly("hotel", "motor");
        assertThat(search(places, "nha nghi da nang", null, 10)).extracting(hit -> hit.place().id())
                .containsExactly("hotel", "motor");
    }

    @Test
    void theNameStartsAfterTheKind() {
        PlaceSearchEngine places = engineWith(List.of(place("1", "Nhà Thuốc Thái Bình Minh"),
                place("2", "Nhà Thuốc Bình Minh Lê Lợi")));

        assertThat(search(places, "hiệu thuốc bình minh", null, 10)).extracting(hit -> hit.place().id())
                .containsExactly("2", "1");
    }

    @Test
    void aTypingErrorAfterTheKindIsCorrected() {
        PlaceSearchEngine places = engineWith(List.of(place("1", "Nhà Thuốc Hoa Mai", "12 Lê Lợi"),
                place("2", "Greenmed Lê Lợi", "12 Lê Lợi")));

        assertThat(search(places, "nha thuoc greemed", null, 50)).extracting(hit -> hit.place().id()).contains("2");
    }

    @Test
    void wordsAreInOrderOnlyInsideOneSpellingOfAPlace() {
        PlaceSearchEngine places = engineWith(List.of(
                place("rice", "Cơm Tấm Mai", "15A Lê Văn Sỹ, Phường 1, Quận Tân Bình, Thành phố Hồ Chí Minh"),
                place("noodles", "Phở Lễ", "20 Nguyễn Trãi, Quận 5, Thành phố Hồ Chí Minh")));

        assertThat(search(places, "quán phở lễ", null, 10)).first().extracting(hit -> hit.place().id())
                .isEqualTo("noodles");
    }

    @Test
    void placesThatMissMoreThanTheKindStillMissWords() {
        PlaceSearchEngine places = engineWith(List.of(place("other", "Hoa Mai Lê Lợi"),
                place("pharmacy", "Nhà Thuốc Hoa Mai Lê Lợi")));

        assertThat(search(places, "nhà thuốc hoa mai lê lợi pasteur", null, 10)).extracting(hit -> hit.place().id())
                .containsExactly("pharmacy", "other");
        assertThat(search(places, "nhà thuốc hoa mai lê lợi pasteur", null, 10))
                .allSatisfy(hit -> assertThat(hit.score().match()).isEqualTo(Score.MatchType.PARTIAL));
    }

    @Test
    void theKindAloneIsNoName() {
        PlaceSearchEngine places = engineWith(List.of(place("kind", "Nhà Thuốc"), place("word", "Hàng Xanh"),
                place("shop", "Siêu Thị")));

        assertThat(search(places, "siêu thị lan", null, 10)).extracting(hit -> hit.place().id()).containsExactly("shop");
        assertThat(search(places, "nhà thuốc lan", null, 10)).extracting(hit -> hit.place().id()).containsExactly("kind");
        assertThat(search(places, "nhà hàng", null, 10)).extracting(hit -> hit.place().id()).contains("word");
    }

    @ParameterizedTest
    @CsvSource({"hb 24, HB24 Lê Lợi", "hb 2, HB24 Lê Lợi", "hb24, HB24 Lê Lợi", "daily mart, DailyMart Hai Bà Trưng",
            "daily m, DailyMart Hai Bà Trưng", "lo op mart, Loopmart Cống Quỳnh", "mega c, MegaC Miền Đông",
            "tp bank, TPBank Lê Lợi", "tpbank, TPBank Lê Lợi", "qmart, Q Mart", "q mart, Q Mart", "moon coffee, MoonCoffee Lê Lợi",
            "moon cof, MoonCoffee Lê Lợi", "q mobile, QMobile Lê Lợi", "phở 36, Pho36 Lê Lợi"})
    void wordsTypedApartFindTheOneWordOfAPlace(String query, String name) {
        PlaceSearchEngine shops = engineWith(Stream.of("HB24 Lê Lợi", "Nhà Thuốc 25 Lê Lợi", "DailyMart Hai Bà Trưng",
                        "Loopmart Cống Quỳnh", "Mart Hai Bà Trưng", "MegaC Miền Đông", "TPBank Lê Lợi", "Q Mart",
                        "Sao Mai Bank Thành Phố", "MoonCoffee Lê Lợi", "QMobile Lê Lợi", "Pho36 Lê Lợi")
                .map(shop -> place(shop, shop)).toList());

        assertThat(search(shops, query, null, 10)).first().extracting(hit -> hit.place().name()).isEqualTo(name);
    }

    @Test
    void streetsNamedAfterADayAreFoundInEveryForm() {
        PlaceSearchEngine shops = engineWith(List.of(place("1", "Hoa Mai", "285 3/2, Quận 10"),
                place("2", "Hoa Mai", "285 Đường 3 Tháng 2, Quận 10"), place("3", "Hoa Mai", "285 Ba Tháng Hai, Quận 10"),
                place("4", "Hoa Mai Đ. 3/2", "9 Lê Lợi, Quận 10"), place("house", "Hoa Mai", "3/2 Trần Phú, Quận 10"),
                place("5", "Bệnh viện 30-4", "9 Sư Vạn Hạnh"), place("6", "Hoa Lan", "12 CMT8, Quận 3"),
                place("7", "Hoa Lan", "14 Cách Mạng Tháng Tám, Quận 3")));

        for (String query : List.of("hoa mai 3/2", "hoa mai 3 thang 2", "hoa mai ba thang hai", "hoa mai 3-2")) {
            assertThat(search(shops, query, null, 10)).as(query).filteredOn(hit -> !hit.place().id().equals("house"))
                    .allSatisfy(hit -> assertThat(hit.score().match()).isNotEqualTo(Score.MatchType.PARTIAL))
                    .extracting(hit -> hit.place().id()).containsExactlyInAnyOrder("1", "2", "3", "4");
        }
        for (String query : List.of("benh vien 30/4", "benh vien 30-4", "bệnh viện 30 tháng 4")) {
            assertThat(search(shops, query, null, 10)).as(query).first().satisfies(hit -> {
                assertThat(hit.place().id()).isEqualTo("5");
                assertThat(hit.score().match()).isNotEqualTo(Score.MatchType.PARTIAL);
            });
        }
        for (String query : List.of("hoa lan cmt8", "hoa lan cmt 8", "cách mạng tháng tám", "cach mang thang 8")) {
            assertThat(search(shops, query, null, 10)).as(query)
                    .extracting(hit -> hit.place().id()).containsExactlyInAnyOrder("6", "7");
        }
        assertThat(search(shops, "3/2 tran phu", null, 10)).first()
                .extracting(hit -> hit.place().id()).isEqualTo("house");
    }

    @ParameterizedTest
    @ValueSource(strings = {"phở tự an", "pho tu an"})
    void neighbouringSyllablesAreNoOtherWord(String query) {
        PlaceSearchEngine shops = engineWith(List.of(place("1", "Phở Tuấn"), place("2", "Phở Tự An")));

        assertThat(search(shops, query, null, 10)).extracting(hit -> hit.place().name())
                .containsExactly("Phở Tự An");
    }

    @ParameterizedTest
    @CsvSource({"cof, 1", "coffee, 1", "cafe, 2", "bv, 3", "nha cafe, 2", "hcm, 4"})
    void aShortFormCanBeTheStartOfAnotherWord(String query, String id) {
        PlaceSearchEngine shops = engineWith(List.of(place("1", "Coffeeholic"), place("2", "Nhà Cafeteria Bách Khoa"),
                place("3", "BVMart Lê Lợi"), place("4", "HCMUTE"), place("5", "Quán Ăn Bình Minh")));

        assertThat(search(shops, query, null, 10)).extracting(hit -> hit.place().id()).containsExactly(id);
    }

    @Test
    void howPlacesWriteACityDoesNotDecideWhichAreFound() {
        List<Place> places = new ArrayList<>();
        places.add(place("bank", "Saomaibank Chi Nhánh TP.HCM", "12 Lê Lợi, Phường Bến Nghé, Quận 1, TP.HCM"));
        for (int i = 0; i < 1500; i++) {
            places.add(place("p" + i, "Chi Nhánh " + i, i % 4 == 0
                    ? "12 Lê Lợi, P. Bến Nghé, Quận 1, TP.HCM"
                    : "12 Lê Lợi, Phường Bến Nghé, Quận 1, TP.HCM"));
            places.add(place("o" + i, "Nhà Thuốc " + i, "12 Lê Lợi, P. Hải Châu, Đà Nẵng"));
        }

        assertThat(search(engineWith(places), "chi nhanh hcm", null, 10)).first()
                .extracting(hit -> hit.place().id()).isEqualTo("bank");
    }

    @Test
    void aNameWithTwoKindsOfShortFormsIsStillTheName() {
        PlaceSearchEngine shops = engineWith(List.of(place("1", "Cafe H. Lan"), place("2", "BV H. Củ Chi")));

        assertThat(search(shops, "cafe h lan", null, 10)).first()
                .satisfies(hit -> assertThat(hit.place().id()).isEqualTo("1"))
                .satisfies(hit -> assertThat(hit.score().match()).isEqualTo(Score.MatchType.NAME));
        assertThat(search(shops, "bv h cu chi", null, 10)).first()
                .satisfies(hit -> assertThat(hit.place().id()).isEqualTo("2"))
                .satisfies(hit -> assertThat(hit.score().match()).isEqualTo(Score.MatchType.NAME));
    }

    @Test
    void wordsWithAccentsAreNoPartOfAnotherWord() {
        PlaceSearchEngine shops = engineWith(List.of(place("1", "Photo Minh"), place("2", "Phở Toàn"),
                place("3", "Gara Ô Tô Minh"), place("4", "Gà Rán Ngon")));

        assertThat(search(shops, "phở to", null, 10)).first().extracting(hit -> hit.place().id()).isEqualTo("2");
        assertThat(search(shops, "gà ra", null, 10)).first().extracting(hit -> hit.place().id()).isEqualTo("4");
    }

    @Test
    void aLetterThatCanBeAShortFormIsAlsoFoundWithoutItsDot() {
        PlaceSearchEngine shops = engineWith(List.of(place("1", "Tạp Hoá H. Lan"), place("2", "Quán H Tạp Hoá Lan"),
                place("3", "Lô D.12"), new Place("4", "Kho", Address.of("12 Đ. Lê Lợi"), new GeoPoint(10.9, 106.5),
                        Map.of())));

        assertThat(search(shops, "tap hoa h lan", null, 10)).first().extracting(hit -> hit.place().id())
                .isEqualTo("1");
        for (String query : List.of("lo d 12", "lô d12", "lô d.12")) {
            assertThat(search(shops, query, null, 10)).as(query).extracting(hit -> hit.place().id())
                    .containsExactly("3");
        }
        assertThat(search(shops, "12 d le loi", null, 10)).first()
                .satisfies(hit -> assertThat(hit.place().id()).isEqualTo("4"))
                .satisfies(hit -> assertThat(hit.score().match()).isEqualTo(Score.MatchType.NAME));
    }

    /** The mistyped word may be common, so that it says little: the place that has it still comes first. */
    @Test
    void aTypingErrorInTheAddressDoesNotPreferPlacesWithoutTheWord() {
        List<Place> places = new ArrayList<>(IntStream.range(0, 300)
                .mapToObj(i -> new Place("other" + i, "Quán " + i, Address.of("5 Nguyễn Trãi, Hà Nội"),
                        new GeoPoint(21, 105.8), Map.of()))
                .toList());
        places.add(new Place("other", "Chợ Phượng", Address.of("5 Nguyễn Trãi, Hà Tĩnh"), new GeoPoint(18.3, 105.9),
                Map.of()));
        places.add(new Place("meant", "Chợ Phượng", Address.of("5 Nguyễn Trãi, Hà Nội"), new GeoPoint(21, 105.8),
                Map.of()));

        assertThat(search(engineWith(places), "cho phuong ha nooi", null, 10)).first()
                .extracting(hit -> hit.place().id()).isEqualTo("meant");
    }

    @Test
    void aStreetOrDistrictIsFoundWithAndWithoutItsShortForm() {
        PlaceSearchEngine shops = engineWith(List.of(
                new Place("1", "Kho A", Address.of("12 Đ. Lê Lợi, H. Củ Chi"), new GeoPoint(10.9, 106.5), Map.of()),
                new Place("2", "Kho B", Address.of("20 Đường Lê Lợi, Huyện Củ Chi"), new GeoPoint(10.9, 106.5),
                        Map.of())));

        for (String query : List.of("đường lê lợi", "đ. lê lợi", "duong le loi", "huyện củ chi", "h. củ chi")) {
            assertThat(search(shops, query, null, 10)).as(query).extracting(hit -> hit.place().id())
                    .containsExactlyInAnyOrder("1", "2");
        }
    }

    /** Most addresses leave the word out. "Pho" can be "phở", and a street with a number keeps its word. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "đường lê lợi         | without with", "đ. lê lợi        | without with", "duong le loi  | without with",
            "đường lê             | without with", "phố lê lợi       | without with noodles",
            "quán bình an đường lê lợi | without", "12 đường lê lợi  | without",      "đường thành thái | theatre",
            "phở lê lợi           | noodles",      "pho le loi       | noodles",      "đường số 5    | number",
            "đường 5              | number sun",   "ánh dương quang trung | sun",     "anh duong quan 5 | sun",
            "đường hàng bạc       | hanoi"})
    void aStreetIsFoundInAddressesWithoutTheWordForIt(String query, String ids) {
        PlaceSearchEngine places = engineWith(List.of(
                place("without", "Quán Cơm Bình An", "12 Lê Lợi, Phường Bến Thành, Quận 1"),
                place("with", "Tạp Hóa Hoa Mai", "45 Đường Lê Lợi, Phường Bến Thành, Quận 1"),
                place("noodles", "Phở Hòa", "Phường Bến Thành, Quận 1, Chợ Lê Lợi"),
                place("sun", "Nhà Hàng Ánh Dương", "30 Quang Trung, Phường 4, Quận 5"),
                place("other", "Nhà Hàng Ánh Dao", "7 Quang Trung, Phường 4, Quận 5"),
                place("theatre", "Kịch Hoa Mai", "7A Thành Thái, Phường 14, Quận 10"),
                place("house", "Kho", "Số 12 Hai Bà Trưng, Phường 4, Quận 5"),
                place("hanoi", "Kho", "8 Phố Hàng Bạc, Quận Hoàn Kiếm, Thành phố Hà Nội"),
                place("number", "Kho", "10 Đường Số 5, Phường Linh Trung")));

        assertThat(search(places, query, null, 10)).extracting(hit -> hit.place().id())
                .containsExactlyInAnyOrder(ids.split(" "));
    }

    /** The other place has the word, so that only places with all words are shown. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "đường 3/2                | Kho                | 123 3 Tháng 2 | Kho                 | 9 Đường 3/2",
            "đường 3 tháng 2          | Kho                | 99 3/2        | Kho                 | 9 Đường 3/2",
            "phố núi đường lê lợi     | Quán Phố Núi       | 20 Lê Lợi     | Quán Phố Núi        | 9 Đường Lê Lợi",
            "nhà thuốc tây đường láng | Nhà Thuốc An Phát | 355 Láng      | Nhà Thuốc Sao Mai | 9 Đường Láng",
            "đường phố huế            | Kho                | 20 Phố Huế    | Kho                 | 9 Đường Phố Huế"})
    void anAddressWithoutTheWordForItsStreetIsNotHidden(
            String query, String name, String address, String otherName, String other) {
        PlaceSearchEngine places = engineWith(List.of(place("without", name, address), place("with", otherName, other),
                place("3", "Kho", "9 Đường Số 3, Phường 2"), place("4", "Nhà Thuốc Hoa Mai", "2 Tây Sơn")));

        assertThat(search(places, query, null, 10)).extracting(hit -> hit.place().id())
                .containsExactly("with", "without");
    }

    @Test
    void aStreetIsNoBusinessOfTheTypedKind() {
        PlaceSearchEngine places = engineWith(List.of(place("street", "Đường Tố Hữu", "Quận Hà Đông, Hà Nội"),
                place("shop", "Nhà Thuốc Sao Mai", "103A Tố Hữu, Quận Hà Đông, Hà Nội")));

        for (String query : List.of("nhà thuốc đường tố hữu", "hiệu thuốc đường tố hữu", "nha thuoc duong to huu")) {
            assertThat(search(places, query, null, 10)).as(query).extracting(hit -> hit.place().id())
                    .containsExactly("shop", "street");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"shop quận 1", "shop quan 1"})
    void anotherNumberIsNotTheDistrictThatWasTyped(String query) {
        PlaceSearchEngine places = engineWith(List.of(place("1982", "Quán 1982", "275 Nguyễn Văn Trỗi, Quận Phú Nhuận"),
                place("shop", "ABC Shop", "197 Trần Hưng Đạo, Quận 1")));

        assertThat(search(places, query, null, 10)).extracting(hit -> hit.place().id()).containsExactly("shop");
    }

    /** The other names have these words too, the last one as the start of "Thuốc". */
    @ParameterizedTest
    @ValueSource(strings = {"hoàng văn thụ", "hoang van thu", "đ. nguyễn ảnh thủ", "d. nguyen anh thu"})
    void wordsScatteredOverANameAreNotTheStreetThatWasTyped(String query) {
        PlaceSearchEngine places = engineWith(List.of(
                place("1", "Nhà Thuốc Vạn Xuân Đinh Tiên Hoàng", "229 Đinh Tiên Hoàng, Quận 1"),
                place("2", "Nhà Thuốc Ánh Dương Nguyễn Văn Cừ", "40 Nguyễn Văn Cừ, Quận 5"),
                place("street", "HB24", query.contains("ho") ? "6 Hoàng Văn Thụ" : "180 Nguyễn Ảnh Thủ")));

        assertThat(search(places, query, null, 10)).first().extracting(hit -> hit.place().id()).isEqualTo("street");
    }

    @ParameterizedTest
    @ValueSource(strings = {"bình minh nhà sách", "binh minh nha sa"})
    void aNameCanBeTypedInAnotherOrder(String query) {
        PlaceSearchEngine places = engineWith(List.of(place("1", "Nhà Thuốc Bình Minh", "5 Sa Đéc"),
                place("2", "Nhà Sách Bình Minh", "383 Nguyễn Văn Cừ")));

        assertThat(search(places, query, null, 10)).first().satisfies(hit -> {
            assertThat(hit.place().id()).isEqualTo("2");
            assertThat(hit.score().match()).isEqualTo(Score.MatchType.NAME);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"số 13 nguyễn du", "so nha 13 nguyen du", "Số 13, đường Nguyễn Du", " so\u0302\u0301 13 nguyễn du"})
    void theWordNumberBeforeAHouseDoesNotCount(String query) {
        PlaceSearchEngine places = engineWith(List.of(place("other", "Kho", "Số 244 Cộng Hòa"),
                place("wanted", "Mỹ Hạnh", "13 Nguyễn Du"), place("road", "Kho", "9 Đường Số 5, Quận 7")));

        assertThat(search(places, query, null, 10)).first().satisfies(hit -> {
            assertThat(hit.place().id()).isEqualTo("wanted");
            assertThat(hit.score().match()).isEqualTo(Score.MatchType.NAME);
        });
        assertThat(search(places, "số 5 quận 7", null, 10)).first().extracting(hit -> hit.place().id())
                .isEqualTo("road");
    }

    /** The address is what the user looks for, so it counts like a name. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "12 le loi            | 12 Lê Lợi, Quận 1             | NAME",
            "12 le lo             | 12 Lê Lợi, Quận 1             | NAME",
            "12 lê lợi            | Số 12 đường Lê Lợi, Quận 1    | NAME",
            "12 đường lê lợi      | 12 Đường Lê Lợi, Quận 1       | NAME",
            "12 đường lê lợi      | 12 Lê Lợi, Quận 1             | NAME",
            "12 le loi quan 1     | 12 Lê Lợi, P. Bến Nghé, Quận 1 | NAME",
            "12 le loi quan 3     | 12 Lê Lợi, P. Bến Nghé, Quận 1 | PARTIAL",
            "le loi quan 1        | Lê Lợi, Quận 1                | FULL",
            "12 le loi            | 112 Lê Lợi, Quận 1            | PARTIAL",
            "12 le loi            | 9/12 Lê Lợi, Quận 1           | FULL",
            "12 le                | 12 Lê Lợi, Quận 1             | FULL",
            "12 le loi            | 12                            | PARTIAL",
            "12 loi le            | 12 Lê Lợi, Quận 1             | FULL",
            "8 phố hàng bạc       | 8 Hàng Bạc, Quận Hoàn Kiếm, Thành phố Hà Nội | NAME",
            "12 đường an dương vương | 12 An Dương Vương, Quận 5  | NAME",
            "12/5 le loi          | 12/5 Đường Lê Lợi, Quận 1    | NAME",
            "12/5 đường lê lợi    | 12/5 Lê Lợi, Quận 1          | NAME",
            "12 le loi            | Số nhà 12 Lê Lợi, Quận 1      | NAME",
            "285 3/2              | 285 Đường 3 Tháng 2, Quận 10  | NAME",
            "285 3 tháng 2        | 285 3/2, Quận 10              | NAME",
            "12 li thuong kiet    | 12 Lý Thường Kiệt, Quận 10    | NAME",
            "3 thang 2            | 3 Tháng 2, Quận 10            | FULL",
            "3/2 quan 10          | 3 Tháng 2, Quận 10            | FULL",
            "3/2 quan 10          | 3/2, Quận 10                  | FULL",
            "3/2 tran phu         | 3/2 Trần Phú, Quận 10         | NAME",
            "5 quan 10            | 5 Lý Thường Kiệt, Phường 5, Quận 10 | FULL",
            "12/5 pho hang bac    | 12/5 Hàng Bạc, Quận Hoàn Kiếm, Thành phố Hà Nội | NAME",
            "12 thang long        | 12 Thăng Long, Quận 10        | NAME"})
    void aTypedHouseIsTheNameOfAnAddress(String query, String address, Score.MatchType match) {
        PlaceSearchEngine places = engineWith(List.of(place("1", "Kho Lê", address), place("2", "Mỹ Hạnh", "9 Tô Ký")));

        assertThat(search(places, query, null, 10)).filteredOn(hit -> hit.place().id().equals("1"))
                .extracting(hit -> hit.score().match()).containsExactly(match);
    }

    /** Without accents, "anh duong" also has the word for a street. */
    @Test
    void theWordForAStreetCanBelongToTheName() {
        PlaceSearchEngine places = engineWith(List.of(place("sun", "Ánh Dương", "12 Quang Trung, Quận 1"),
                place("other", "Anh Minh", "14 Quang Trung, Quận 1")));

        assertThat(search(places, "anh duong quang trung", null, 10)).first().satisfies(hit -> {
            assertThat(hit.place().id()).isEqualTo("sun");
            assertThat(hit.score().signals().phrase()).isEqualTo(1);
        });
    }

    @Test
    void aStreetTypedWithItsAccentsIsNoPartOfAName() {
        PlaceSearchEngine places = engineWith(List.of(
                new Place("sun", "Ánh Dương Trần Phú", Address.of("5 Lê Lợi, Hà Nội"), new GeoPoint(21, 105.8), Map.of()),
                place("near", "Tiệm Bánh", "12 Trần Phú, Quận 5"),
                place("road", "Phở Đường Trần Phú", "8 Lê Lợi, Quận 5")));

        assertThat(search(places, "đường trần phú", new GeoPoint(10, 105), 10)).extracting(hit -> hit.place().id())
                .containsExactly("road", "near", "sun");
        assertThat(search(places, "ánh dương trần phú", new GeoPoint(10, 105), 10)).first()
                .extracting(hit -> hit.place().id()).isEqualTo("sun");
    }

    @Test
    void aStreetWithANumberKeepsTheWordNumber() {
        PlaceSearchEngine places = engineWith(List.of(place("house", "Mỹ Hạnh", "5 Nguyễn Du"),
                place("road", "Kho", "9 Đường Số 5, Quận 7")));

        assertThat(search(places, "số 5", null, 10)).extracting(hit -> hit.place().id()).containsExactly("road");
    }

    @Test
    void hoChiMinhCityIsAlsoSaigon() {
        PlaceSearchEngine places = engineWith(Stream.of(
                        place("hcm", "Greenmed", "258 Nguyễn Oanh, Quận Gò Vấp, TP.HCM"),
                        place("hanoi", "Greenmed", "35 Láng Hạ, Hà Nội"),
                        place("centre", "Saigon Centre", "65 Lê Lợi, TP.HCM"))
                .map(place -> new Place(place.id(), place.name(),
                        SampleData.DIRECTORY.read(place.address().text(), null, null, null), place.point(), Map.of())).toList());

        for (String query : List.of("greenmed sài gòn", "greenmed sai gon", "greenmed saigon")) {
            assertThat(search(places, query, null, 10)).as(query).extracting(hit -> hit.place().id())
                    .containsExactly("hcm");
        }
        assertThat(search(places, "saigon centre", null, 10)).first().extracting(hit -> hit.place().id())
                .isEqualTo("centre");
    }

    @Test
    void theNameOfAStreetIsNotTheNameOfAPlaceOnIt() {
        PlaceSearchEngine places = engineWith(List.of(place("1", "Lê Lợi", "12 Lê Lợi")));

        assertThat(search(places, "đường lê lợi", null, 10)).first()
                .extracting(hit -> hit.score().match()).isEqualTo(Score.MatchType.FULL);
    }

    @Test
    void manyAddressesWithTheWordForAStreetDoNotHideANearOneWithoutIt() {
        GeoPoint focus = new GeoPoint(10.77, 106.7);
        List<Place> places = new ArrayList<>(IntStream.range(0, 300)
                .mapToObj(i -> place("far" + i, "Quán " + i, i + " Đường Lê Lợi")).toList());
        places.add(new Place("near", "Quán Bình An", Address.of("12 Lê Lợi"), focus, Map.of()));

        assertThat(search(engineWith(places), "đường lê lợi", focus, 10)).first()
                .extracting(hit -> hit.place().id()).isEqualTo("near");
    }

    @Test
    void theCountryIsFoundInItsShortForm() {
        PlaceSearchEngine places = engineWith(List.of(place("1", "Cty TNHH Hoa Mai VN"), place("2", "Hoa Mai Sài Gòn"),
                place("3", "VNPT Hoa Mai")));

        assertThat(search(places, "hoa mai việt nam", null, 10)).extracting(hit -> hit.place().id())
                .containsExactly("1");
        assertThat(search(places, "hoa mai vn", null, 10)).extracting(hit -> hit.place().id()).contains("1", "3");
    }

    @ParameterizedTest
    @ValueSource(strings = {"vn airlines", "việt nam airlines", "vietnam airlines", "viet nam air", "vn a"})
    void theCountryCanBeOneWord(String query) {
        PlaceSearchEngine places = engineWith(List.of(place("airline", "Vietnam Airlines"),
                place("1", "Mailan Việt Nam"), place("2", "Moonoil VN"), place("3", "VN Mobile")));

        assertThat(search(places, query, null, 10)).extracting(hit -> hit.place().id()).containsExactly("airline");
        assertThat(search(places, query, null, 10)).extracting(hit -> hit.score().match())
                .doesNotContain(Score.MatchType.PARTIAL);
    }

    /** More places have the words of the short form in their address than are looked at. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"vn | VNPT | , Việt Nam", "vn | VNPT | , VN", "hcm | HCMUTE | , TP.HCM"})
    void aNameThatStartsWithAShortFormIsNotHiddenByAddresses(String query, String name, String end) {
        List<Place> places = new ArrayList<>(IntStream.range(0, 1_500)
                .mapToObj(i -> place("other" + i, "Tạp Hóa " + i, i + " Lê Lợi" + end)).toList());
        places.add(place("wanted", name, "9 Trần Phú" + end));

        assertThat(search(engineWith(places), query, null, 10)).first().extracting(hit -> hit.place().id())
                .isEqualTo("wanted");
    }

    @Test
    void shortFormsHaveTheAccentsOfTheirWords() {
        PlaceSearchEngine shops = engineWith(List.of(
                place("1", "Cafe Trung Sơn"), place("2", "Cà Phê Trung Sơn Legend")));

        assertThat(search(shops, "cà phê trung sơn", null, 10)).first()
                .satisfies(hit -> assertThat(hit.place().id()).isEqualTo("1"))
                .satisfies(hit -> assertThat(hit.score().match()).isEqualTo(Score.MatchType.EXACT));
    }

    @Test
    void theNameAsItIsWrittenIsTheNameToo() {
        PlaceSearchEngine shops = engineWith(List.of(
                new Place("near", "Moonlake Coffee", Address.of(""), new GeoPoint(10.78, 106.70), Map.of()),
                new Place("far", "Moonlake Coffee Cộng Hòa", Address.of(""), new GeoPoint(10.95, 106.80), Map.of())));

        for (String query : List.of("moonlake c", "moonlake co", "moonlake cof", "moonlake coffee")) {
            assertThat(search(shops, query, new GeoPoint(10.78, 106.70), 10)).as(query).first()
                    .extracting(hit -> hit.place().id()).isEqualTo("near");
        }
    }

    @Test
    void wordWeightsAreThoseOfASearch() {
        SearchCriteria criteria = new SearchCriteria(
                TextNormalizer.words("cho phuong"), List.of(), List.of(), List.of(), "", null, AdminAreas.UNKNOWN,
                properties.weights());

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

    @ParameterizedTest
    @ValueSource(strings = {"ĐH 409", "ĐH 409\u0301", "ĐH 4\u032309"})
    void anAccentWithoutItsLetterDoesNotBreakTheSearch(String query) {
        PlaceSearchEngine shops = engineWith(List.of(place("shop", "Tạp Hóa ĐH409")));
        assertThat(search(shops, query, null, 10)).extracting(hit -> hit.place().id()).containsExactly("shop");
    }

    @Test
    void scoresAreOrderedAndBounded() {
        List<Hit> hits = search("nhà thuốc trần phú", new GeoPoint(10.0, 105.7), 50);

        assertThat(hits).hasSizeGreaterThan(5);
        assertThat(hits).extracting(Hit::score).isSorted();
        assertThat(hits).allSatisfy(hit -> assertThat(hit.score().value()).isBetween(0.0, 1.0));
    }
}
