package com.geosearch.search.model;

import static com.geosearch.search.model.PlaceText.UNFINISHED_WORD;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PlaceTextTest {

    /** The name can also start after the four words of the brand. */
    private static final int BRAND = 1 << 4;

    private final PlaceText place = PlaceText.of("Nhà Thuốc Hoa Mai Chợ Phượng", "Quận 5,Thành Phố Hồ Chí Minh", "");

    /** Coverage with every word counting the same. */
    private static double coverage(PlaceText text, List<String> query) {
        double[] wordWeights = new double[query.size()];
        Arrays.fill(wordWeights, 1);
        return text.coverage(query, wordWeights);
    }

    @ParameterizedTest
    @CsvSource({
            "phuong, 1",
            "phuogn, 0.6",
            "phuonn, 0.6",
            "phuongg, 0.6",
            "phong, 0.6",
            "quong, 0",
            "phxxng, 0",
    })
    void oneTypoCountsLessThanTheRightWord(String typed, double expected) {
        assertThat(coverage(place, List.of(typed, "cho"))).isEqualTo((expected + 1) / 2);
    }

    @ParameterizedTest
    @CsvSource({"cua hang dinh tien haong, cua hang dinh tien hoang", "haong anh, hoang anh", "haong, hang",
            "cua haong, cua hang", "tine haong, tien hoang"})
    void aTypingErrorIsTheWordThatStandsNextToTheOthers(String query, String expected) {
        PlaceText shop = PlaceText.of("Cửa Hàng Đinh Tiên Hoàng", "12 Hoàng Anh", "");

        assertThat(shop.corrected(List.of(query.split(" ")))).containsExactly(expected.split(" "));
    }

    @Test
    void shortWordsAndNumbersAreNeverCorrected() {
        PlaceText road = PlaceText.of("Chợ TL928", "", "");

        assertThat(coverage(road, List.of("tl965", "x"))).isZero();
        assertThat(coverage(road, List.of("cha", "x"))).isZero();
    }

    @ParameterizedTest
    @CsvSource({
            "nhathuoc, nha thuoc",
            "nhathuochoamai, nha thuoc hoa mai",
            "hoamai cho, hoa mai cho",
            "chophu, cho phu",
            "chophu quan, chophu quan",
            "nhat, nha t",
            "nha, nha",
            "phuogn, phuogn",
            "thuocnha, thuocnha",
            "nhathuochoamaicho, nhathuochoamaicho",
    })
    void wordsWithoutASpaceAreReadAsThisPlaceWritesThem(String typed, String expected) {
        assertThat(String.join(" ", place.spelled(List.of(typed.split(" "))))).isEqualTo(expected);
    }

    @Test
    void joinedWordsCountLikeSeparateOnes() {
        assertThat(coverage(place, List.of("nhathuoc"))).isEqualTo(1);
        assertThat(coverage(place, List.of("chophu"))).isEqualTo(UNFINISHED_WORD);
        assertThat(coverage(PlaceText.of("Số 19 Lô 6", "19 6", ""), List.of("196")))
                .as("numbers are never put together").isZero();
    }

    @Test
    void heavierWordsCountMore() {
        assertThat(place.coverage(List.of("phuong", "zzzz"), new double[] {3, 1})).isEqualTo(0.75);
    }

    @Test
    void coverageIgnoresOrderAndAllowsAnUnfinishedLastWord() {
        assertThat(coverage(place, List.of("phuong", "cho"))).isEqualTo(1);
        assertThat(coverage(place, List.of("cho", "ph"))).isEqualTo((1 + UNFINISHED_WORD) / 2);
        assertThat(coverage(place, List.of("ph", "cho"))).isEqualTo(0.5);
        assertThat(coverage(place, List.of("ha", "noix"))).isZero();
    }

    @Test
    void phraseIsStrongestAtTheStartOfTheNameOrAfterTheBrand() {
        assertThat(place.phrase(List.of("nha", "thu"), BRAND)).isEqualTo(UNFINISHED_WORD);
        assertThat(place.phrase(List.of("cho", "phuong", "quan"), BRAND)).isEqualTo(1);
        assertThat(place.phrase(List.of("quan", "5"), BRAND)).isEqualTo(0.8);
        assertThat(place.phrase(List.of("ho", "chi"), BRAND)).isEqualTo(0.6);
        assertThat(place.phrase(List.of("phuong", "cho"), BRAND)).isZero();
        assertThat(place.phrase(List.of("minh", "x"), BRAND)).isZero();
    }

    @Test
    void wholeWordsBeatUnfinishedOnes() {
        List<String> query = List.of("tran", "phu");
        PlaceText exact = PlaceText.of("Trần Phú", "", "");
        PlaceText longer = PlaceText.of("Trần Phước Hưng", "", "");

        assertThat(exact.phrase(query, 0)).isGreaterThan(longer.phrase(query, 0));
        assertThat(coverage(exact, query)).isGreaterThan(coverage(longer, query));
    }

    @Test
    void wordsInOrderWithOthersInBetweenMatchLess() {
        PlaceText withGap = PlaceText.of("Nhà Thuốc Hoa Mai TDP Lê Lợi", "", "");

        // The order counts 0.4, and two of the three pairs of neighbours that share of 0.2.
        assertThat(withGap.phrase(List.of("hoa", "mai", "le", "loi"), BRAND))
                .isCloseTo(0.4 + 0.2 * 2 / 3, within(1e-9));
        assertThat(withGap.phrase(List.of("le", "loi"), BRAND)).isEqualTo(0.6);
        assertThat(withGap.phrase(List.of("le", "loi", "hoa", "mai"), BRAND)).isCloseTo(0.2 * 2 / 3, within(1e-9));
    }

    @Test
    void wordsThatBelongTogetherCountMoreThanTheSameWordsApart() {
        PlaceText quan5 = PlaceText.of("Nhà Thuốc An Bình", "Phường 8, Quận 5", "");
        PlaceText quan8 = PlaceText.of("Nhà Thuốc Lạc Long Quân", "Phường 5, Quận 8", "");

        for (List<String> query : List.of(
                List.of("nha", "thuoc", "quan", "5"), List.of("quan", "5", "nha", "thuoc"))) {
            assertThat(quan5.phrase(query, 0)).isGreaterThan(quan8.phrase(query, 0));
        }
    }

    @Test
    void aPhraseDoesNotRunFromTheMiddleOfTheNameIntoTheAddress() {
        PlaceText shop = PlaceText.of("Tiệm Chợ", "Phường 1, Hà Nội", "");

        assertThat(shop.phrase(List.of("cho", "phuong"), 0)).isZero();
        assertThat(shop.phrase(List.of("tiem", "cho", "phuong"), 0)).isEqualTo(1);
        assertThat(shop.phrase(List.of("tiem", "ha", "noi"), 0)).isEqualTo(0.5);
        assertThat(shop.phrase(List.of("cho", "ha", "noi"), 0)).isEqualTo(0.1);
    }

    @Test
    void wordsAreInOrderInsideOneSpellingOfTheAddress() {
        PlaceText place = PlaceText.of("Phở Hòa", "260C Lê Văn Sỹ, Phường 1, Quận 3", "");

        assertThat(place.phrase(List.of("le", "van", "si", "quan", "3"), 0)).isCloseTo(0.4 + 0.2 * 3 / 4, within(1e-9));
        assertThat(place.phrase(List.of("quan", "3", "le", "van", "si"), 0)).isCloseTo(0.2 * 3 / 4, within(1e-9));
        assertThat(place.phrase(List.of("pho", "quan", "3", "le", "van", "si"), 0)).isCloseTo(0.2 * 3 / 5, within(1e-9));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "12A Lê Lợi, Quận 1           | kho duong le loi | 1",  "Lê Lợi, Quận 1          | duong le  | 0",
            "Số 12/5 Lê Lợi               | duong le loi     | 0",  "Lô A5 Lê Lợi            | duong le  | 0",
            "8 Phố Hàng Bạc               | duong hang bac   | 0",  "12 Lê Lợi               | duong     | -1",
            "Tầng 2 Hoa Mai, Lê Lợi       | duong le loi     | -1", "12 Đường Lê Lợi         | duong le  | -1",
            "Thành phố Hà Nội             | duong ha noi     | -1", "Phường 4, Quận 5        | duong quan | -1",
            "Số 5 Trần Phú                | duong so 5       | -1", "3 Tháng 2               | duong 3   | -1",
            "336 3 Tháng 2, Quận 10       | duong 3 thang 2  | 0",  "12 Đường 3 Tháng 2      | duong 3 thang 2 | -1",
            "12 Lê Lợi                    | duong l          | 0",  "12 Lê Lợi               | duong l loi | -1"})
    void anAddressCanLeaveOutTheWordForAStreet(String address, String query, int position) {
        assertThat(PlaceText.of("Kho", address, "").leftOutStreet(List.of(query.split(" ")), "duong")).isEqualTo(position);
    }

    @Test
    void theWholeNameFollowedByItsAddressIsAPhrase() {
        assertThat(place.phrase(List.of("cho", "phuong", "quan", "5"), BRAND)).isEqualTo(1);
        assertThat(place.phrase(List.of("cho", "phuong", "h"), BRAND)).isCloseTo(0.9, within(1e-9));
        assertThat(place.phrase(List.of("cho", "phuong", "da", "nang"), BRAND)).isEqualTo(0.5);
        assertThat(place.phrase(List.of("phuong", "cho", "ha", "noi"), BRAND)).isZero();
        // Without the brand being known, the name starts at its first word only.
        assertThat(place.phrase(List.of("cho", "phuong", "ha", "noi"), 0)).isCloseTo(0.2 / 3, within(1e-9));
    }

    @Test
    void queryLongerThanThePlaceIsNoPhrase() {
        assertThat(PlaceText.of("Chợ", "", "").phrase(List.of("cho", "phuong"), 0)).isZero();
        assertThat(PlaceText.of("", "", "").phrase(List.of("cho"), 0)).isZero();
    }

    @Test
    void aNameWithoutAnythingElseStartsAtItsFirstWord() {
        PlaceText bare = PlaceText.of("Nhà Thuốc Hoa Mai", "Đường 3", "");

        assertThat(bare.phrase(List.of("duong"), 0)).isEqualTo(0.8);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "nha thuoc hoa mai cho phuong                              | EXACT",
            "cho phuong                                                  | EXACT",
            "nha thuoc hoa mai cho phuong quan 5 thanh pho ho chi minh | EXACT",
            "phuong cho                                                  | NAME",
            "cho ph                                                      | NAME",
            "cho phuong quan 5                                           | FULL",
            "cho phuogn                                                  | PARTIAL",
            "ph cho                                                      | PARTIAL",
    })
    void kindOfMatch(String query, Score.MatchType expected) {
        assertThat(place.match(List.of(query.split(" ")), List.of(), BRAND)).isEqualTo(expected);
    }
}
