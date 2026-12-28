package com.geosearch.geography.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.geosearch.common.util.Synonyms;
import com.geosearch.geography.model.Address;
import com.geosearch.geography.model.AdminAreas;
import com.geosearch.geography.model.Agreement;
import com.geosearch.geography.model.Boundary;
import com.geosearch.support.SampleData;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class AdminDirectoryTest {

    private static final AdminDirectory DIRECTORY = SampleData.DIRECTORY;
    private static final int HO_CHI_MINH = 12;
    private static final int QUAN_5 = 1292;
    private static final int PHUONG_4_QUAN_5 = 656652;
    private static final int CHO_QUAN = 18700;

    private static Address read(String text) {
        return DIRECTORY.read(text, null, null, null);
    }

    /** "street | new units | old units". */
    private static String describe(Address address) {
        return address.street() + " | " + AdminAreas.names(address.areas().current()) + " | "
                + AdminAreas.names(address.areas().old());
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "197 Trần Phú, Phường 4, Quận 5, Thành phố Hồ Chí Minh",
            "197 Trần Phú, P.4, Q.5, TP.HCM",
            "197 Trần Phú, P4, Q5, TPHCM",
            "197 Trần Phú, phuong 04, quan 5, tp ho chi minh",
            "197 Trần Phú , PHƯỜNG 4 ,QUẬN 5,HCM, Việt Nam",
            "197 Trần Phú, Phường 4, Quận 5, Hồ Chí Minh, 700000, Vietnam",
            "197 Trần Phú P4 Q5 TPHCM", "197 Trần Phú P.4 Q.5, TP.HCM", "197 Trần Phú Phường 4 Quận 5 TP HCM",
            "197 Trần Phú F.4, Q5", "197 Trần Phú - F4 - Quận 5"})
    void readsAnOldAddressHoweverItIsWritten(String text) {
        assertThat(describe(read(text))).isEqualTo("197 Trần Phú | Phường Chợ Quán, Thành phố Hồ Chí Minh"
                + " | Phường 4, Quận 5, Thành phố Hồ Chí Minh");
        assertThat(read(text).old()).isTrue();
        assertThat(read(text).text()).isEqualTo(text);
    }

    @ParameterizedTest
    @ValueSource(strings = {"197 Trần Phú Phường 4 Quận 5 TP. Hồ Chí Minh", "197 Trần Phú, Phường 4, Quận 5, TP. Hồ Chí Minh"})
    void readsAnAddressCopiedFromAnywhere(String text) {
        String expected = describe(read(text));
        assertThat(expected).endsWith("Phường 4, Quận 5, Thành phố Hồ Chí Minh");
        for (String copied : List.of(text.replace(' ', '\u00A0'), text.replace(" ", "  "), text.replace(" ", "\r\n"),
                Normalizer.normalize(text, Normalizer.Form.NFD), text.replace("Quận", "\u200BQuận"))) {
            assertThat(describe(read(copied))).isEqualTo(expected);
            assertThat(read(copied).text()).isEqualTo(copied);
        }
    }

    @Test
    void manySpacesDoNotTakeLong() {
        assertTimeoutPreemptively(Duration.ofSeconds(2),
                () -> read("12 Lê Lợi" + " ".repeat(20_000) + "abc" + " ".repeat(20_000) + "Quận 5, TP.HCM"));
    }

    @Test
    void unknownIdsOfALineAreNoOtherUnits() {
        AdminAreas own = read("12 Lê Lợi, Phường Chợ Quán, TP.HCM").areas();
        Boundary province = new Boundary(Boundary.PROVINCE, HO_CHI_MINH, "", "", "");
        Boundary unknown = new Boundary(Boundary.WARD, 999_999, "Phường Chợ Quán", "", "Phường Chợ Quán");

        assertThat(DIRECTORY.areasOf(List.of(province, unknown)).agreementWith(own)).isNotEqualTo(Agreement.DIFFERENT);
        assertThat(DIRECTORY.areasOf(List.of(unknown))).isEqualTo(AdminAreas.UNKNOWN);
        assertThat(DIRECTORY.wanted(HO_CHI_MINH, null, 999_999, false).agreementWith(own))
                .as("a filter leaves out what is known to be elsewhere").isEqualTo(Agreement.DIFFERENT);
    }

    @Test
    void readsAWardAfterADotAndWithoutAccents() {
        Address address = read("5 Lê Lợi, P.Ben Nghe, Q.1, TP.HCM");

        assertThat(address.street()).isEqualTo("5 Lê Lợi");
        assertThat(AdminAreas.names(address.areas().old()))
                .isEqualTo("Phường Bến Nghé, Quận 1, Thành phố Hồ Chí Minh");
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {"Huyện Cư M'gar, Tỉnh Đắk Lắk", "Huyen Cu M'gar, Tinh Dak Lak",
            "Huyện Cư Mgar, Tỉnh Đắk Lắk", "Huyện Cư M\u2019gar, Tỉnh Đắk Lắk"})
    void readsUnitsWithAnApostrophe(String text) {
        assertThat(AdminAreas.names(read(text).areas().old())).startsWith("Huyện Cư M");
    }

    @ParameterizedTest
    @ValueSource(strings = {"12 Le Loi, H. Cu Chi, TP HCM", "12 Lê Lợi, H. Củ Chi, TP.HCM", "12 Le Loi, H.Cu Chi, TP HCM",
            "12 Lê Lợi, Huyện Củ Chi, TP.HCM"})
    void readsADistrictWithTheShortFormOfItsKind(String text) {
        assertThat(AdminAreas.names(read(text).areas().old())).startsWith("Huyện Củ Chi");
    }

    @Test
    void readsANewAddress() {
        Address address = read("Số 1, Phường Chương Mỹ, Hà Nội");

        assertThat(describe(address)).as("its wards came from two districts")
                .isEqualTo("Số 1 | Phường Chương Mỹ, Thành phố Hà Nội | Thành phố Hà Nội");
        assertThat(address.old()).isFalse();
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "Xã Trảng Bom, Tỉnh Đồng Nai;       Phường Trảng Bom, Thành phố Đồng Nai",
            "Xa Trang Bom, Dong Nai;            Phường Trảng Bom, Thành phố Đồng Nai",
            "Xã Mỹ Tho, Đồng Tháp;              Phường Mỹ Tho, Tỉnh Đồng Tháp",
            "Xã Mỹ Thọ, Đồng Tháp;              Xã Mỹ Thọ, Tỉnh Đồng Tháp"})
    void aCommuneThatBecameAWardIsTheSame(String text, String expected) {
        assertThat(AdminAreas.names(read("12 Trần Phú, " + text).areas().current())).isEqualTo(expected);
        assertThat(AdminAreas.names(read("12 Trần Phú, Huyện Trảng Bom, Đồng Nai").areas().current()))
                .as("a district").isEqualTo("Thành phố Đồng Nai");
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "the ward is split between two;     Phường Đội Cấn, Quận Ba Đình, Hà Nội; ' | Thành phố Hà Nội | Phường Đội Cấn, Quận Ba Đình, Thành phố Hà Nội'",
            "district or ward;                  Số 1, Ba Đình, Hà Nội;               Số 1, Ba Đình | Thành phố Hà Nội | Thành phố Hà Nội",
            "only the province;                 Số 1, Hà Nội;                        Số 1 | Thành phố Hà Nội | Thành phố Hà Nội",
            "the province of today was three;   Số 1, TP.HCM;                        Số 1 | Thành phố Hồ Chí Minh | ''",
            "a province that is gone;           Số 1, Bình Dương;                    Số 1 | Thành phố Hồ Chí Minh | Tỉnh Bình Dương",
            "an unknown ward;                   Số 1, Phường Xyz, Hà Nội;            Số 1, Phường Xyz | Thành phố Hà Nội | Thành phố Hà Nội",
            "a province with another name;      Phường Thuận Hòa, Thừa Thiên Huế;    Phường Thuận Hòa | Thành phố Huế | Thành phố Huế"})
    void leavesOutWhatIsNotCertain(String reason, String text, String expected) {
        assertThat(describe(read(text))).as(reason).isEqualTo(expected.replace("''", ""));
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {"''", "' , '", "Đường DT614", "Nguyễn Văn Linh", "Điện Biên", "12 Hòa Bình",
            "Số 5, Đường Hà Nội", "Phường 4, Châu Thành", "Phường 4, Huyện Châu Thành", "Việt Nam", "700000", "Điện Biên Phủ",
            "12 Kim Mã, Ba Đình", "Pearl Plaza, Điện Biên Phủ", "Số 720A, Điện Biên Phủ"})
    void anAddressWithoutAProvinceStaysAsItIs(String text) {
        assertThat(read(text)).isEqualTo(Address.of(text));
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "12 Trần Phú, Phường 4, Quận 5;     Phường 4, Quận 5, Thành phố Hồ Chí Minh",
            "12 Trần Phú, Q.5;                  Quận 5, Thành phố Hồ Chí Minh",
            "45 Trần Phú, Nha Trang;            Thành phố Nha Trang, Tỉnh Khánh Hòa",
            "2 Trần Phú, Phường 3, Đà Lạt;      Phường 3, Thành phố Đà Lạt, Tỉnh Lâm Đồng",
            "12 Trần Phú, TP. Điện Biên Phủ;    Thành phố Điện Biên Phủ, Tỉnh Điện Biên",
            "12 Phố Huế, Quận Hai Bà Trưng;     Quận Hai Bà Trưng, Thành phố Hà Nội",
            "Lê Văn Việt, Phường Hiệp Phú, Quận 9;  Phường Hiệp Phú, Thành phố Thủ Đức, Thành phố Hồ Chí Minh",
            "Đường tỉnh 10, Xã Lê Minh Xuân, Huyện Bình Chánh;  Xã Lê Minh Xuân, Huyện Bình Chánh, Thành phố Hồ Chí Minh"})
    void aDistrictThatOnlyOneProvinceHasIsEnough(String text, String expected) {
        assertThat(describe(read(text))).endsWith(expected);
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "12 Lê Lợi, Thị xã Sa Pa, Lào Cai;       12 Lê Lợi | Tỉnh Lào Cai | Thị xã Sa Pa, Tỉnh Lào Cai",
            "12 Le Loi Thi xa Sa Pa Tinh Lao Cai;    12 Le Loi | Tỉnh Lào Cai | Thị xã Sa Pa, Tỉnh Lào Cai",
            "45 Nguyễn Huệ, H. Long Thành, T. Đồng Nai;  45 Nguyễn Huệ | Thành phố Đồng Nai | Huyện Long Thành, Tỉnh Đồng Nai",
            "216 Nguyễn T. Minh Khai Q.3;            216 Nguyễn T. Minh Khai | Thành phố Hồ Chí Minh | Quận 3, Thành phố Hồ Chí Minh"})
    void kindsOfUnitsAreReadInFullAndShort(String text, String expected) {
        assertThat(describe(read(text))).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "45 Lê Lợi, Phường Bến Nghé, TP.HCM;        45 Lê Lợi | Phường Sài Gòn, Thành phố Hồ Chí Minh | Phường Bến Nghé, Quận 1, Thành phố Hồ Chí Minh",
            "Phường Thượng Đình, Hà Nội;                 | Thành phố Hà Nội | Phường Thượng Đình, Quận Thanh Xuân, Thành phố Hà Nội",
            "45 Lê Lợi, Phường 4, TP.HCM;               45 Lê Lợi, Phường 4 | Thành phố Hồ Chí Minh |"})
    void aWardWithoutItsDistrictIsReadWhenTheProvinceHasOnlyOne(String text, String expected) {
        assertThat(describe(read(text)).strip()).isEqualTo(expected.strip());
    }

    @ParameterizedTest
    @ValueSource(strings = {"Saigon", "SG", "Ho Chi Minh City"})
    void otherNamesOfHoChiMinhCityAreRead(String city) {
        assertThat(describe(read("12 Lê Lợi, Phường Bến Nghé, Quận 1, " + city)))
                .isEqualTo(describe(read("12 Lê Lợi, Phường Bến Nghé, Quận 1, TP.HCM")));
    }

    @Test
    void theSynonymsAlsoNameUnits() {
        assertThat(describe(read("5 Lạch Tray, Quận Ngô Quyền, HP"))).doesNotContain("Hải Phòng");
        try {
            Synonyms.use(Synonyms.read("""
                    q => quận
                    hp => hải phòng
                    nq => ngô quyền
                    đđ => đống đa
                    """.getBytes(StandardCharsets.UTF_8)));

            assertThat(List.of("5 Lạch Tray, Quận Ngô Quyền, HP", "5 Lạch Tray, Q. NQ, HP",
                    "5 Lạch Tray, Quận NQ, HP"))
                    .allSatisfy(text -> assertThat(describe(read(text)))
                            .isEqualTo(describe(read("5 Lạch Tray, Quận Ngô Quyền, Hải Phòng"))));
            assertThat(describe(read("5 Láng Hạ, Q. ĐĐ, Hà Nội"))).contains("Quận Đống Đa");
        } finally {
            Synonyms.use(Synonyms.builtIn());
        }
    }

    /** Ba Đình was a district, and is a ward in it now. */
    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "61 Đinh Tiên Hoàng, Hoàn Kiếm, Hà Nội;   61 Đinh Tiên Hoàng | Thành phố Hà Nội | Quận Hoàn Kiếm, Thành phố Hà Nội",
            "Số 12, Kim Mã, Ba Đình, Hà Nội;          Số 12, Kim Mã | Thành phố Hà Nội | Quận Ba Đình, Thành phố Hà Nội",
            "5 Trần Đại Nghĩa, Bình Chánh, TP.HCM;    5 Trần Đại Nghĩa | Thành phố Hồ Chí Minh | Huyện Bình Chánh, Thành phố Hồ Chí Minh",
            "Số 12, Hai Bà Trưng, Hà Nội;             Số 12, Hai Bà Trưng | Thành phố Hà Nội | Thành phố Hà Nội",
            "Hai Bà Trưng, Hà Nội;                    Hai Bà Trưng | Thành phố Hà Nội | Thành phố Hà Nội"})
    void aNameOfADistrictAndAWardIsTheDistrictAroundIt(String text, String expected) {
        assertThat(describe(read(text))).isEqualTo(expected);
    }

    @Test
    void aStreetWithTheNameOfAWardStaysAStreet() {
        for (String text : List.of("Nguyễn Cư Trinh, Quận 1", "Nguyễn Cư Trinh, Quận 1, TP.HCM")) {
            assertThat(describe(read(text))).as(text).startsWith("Nguyễn Cư Trinh | ")
                    .endsWith("| Quận 1, Thành phố Hồ Chí Minh");
        }
        for (String text : List.of("Số 115, Nguyễn Cư Trinh, Quận 1", "115/2A, Nguyễn Cư Trinh, Quận 1, TP.HCM")) {
            assertThat(describe(read(text))).as(text).contains(", Nguyễn Cư Trinh | ")
                    .endsWith("| Quận 1, Thành phố Hồ Chí Minh");
        }
        assertThat(describe(read("136 Trần Hưng Đạo, Nguyễn Cư Trinh, Quận 1"))).startsWith("136 Trần Hưng Đạo | ")
                .endsWith("| Phường Nguyễn Cư Trinh, Quận 1, Thành phố Hồ Chí Minh");
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {"Huyện Quảng Ninh; Tỉnh Quảng Ninh", "Huyện Hòa Bình; Tỉnh Hòa Bình",
            "Huyện Thạnh Hóa; Tỉnh Thanh Hóa"})
    void aDistrictWithTheNameOfAProvinceIsNotTheProvince(String district, String province) {
        assertThat(describe(read("Quốc lộ 1A, " + district))).doesNotContain(province);
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "'Tầng 1, 12 Lê Lợi, Phường 4, Quận 5, TP.HCM';           Tầng 1 | 12 Lê Lợi",
            "'Xã Đàn, Phường Nam Đồng, Quận Đống Đa, Hà Nội';         Xã Đàn",
            "'Huyền Trân Công Chúa, Phường Bến Thành, Quận 1, HCM';   Huyền Trân Công Chúa",
            "'Phương Nam Plaza, 12 Lê Lợi, Phường Xyz, Quận 1, HCM';  Phương Nam Plaza | 12 Lê Lợi",
            "'72 LÊ THÁNH TÔN VÀ 45A LÝ TỰ TRỌNG, QUẬN 1, HCM';       72 LÊ THÁNH TÔN | 45A LÝ TỰ TRỌNG",
            "'Huyện lộ 7, Xã Xyz';                                    Huyện lộ 7"})
    void theStreetsAreThePartsThatAreNoUnits(String text, String parts) {
        assertThat(String.join(" | ", AdminDirectory.partsBeforeUnits(read(text)))).isEqualTo(parts);
    }

    @Test
    void accentsTellNamesApartThatAreOtherwiseEqual() {
        assertThat(describe(read("Xã Ba Tơ, Quảng Ngãi"))).contains("Xã Ba Tơ, Tỉnh Quảng Ngãi");
        assertThat(describe(read("Xã Ba Tô, Quảng Ngãi"))).contains("Xã Ba Tô, Tỉnh Quảng Ngãi");
        assertThat(describe(read("Xa Ba To, Quang Ngai"))).startsWith("Xa Ba To | Tỉnh Quảng Ngãi");
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "Phường Thuận Hóa, Huế; true", "Phường Thuận Hoá, TP Huế; true", "phuong thuan hoa, hue; true",
            "Phường Thuận Hòa, Huế; false", "Phường Thuận Hỏa, Huế; false"})
    void aWardWithOtherAccentsIsAnotherWard(String text, boolean known) {
        assertThat(describe(read(text)).contains("Phường Thuận Hóa, Thành phố Huế")).isEqualTo(known);
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "Số 1, Đăk Lăk; Tỉnh Đắk Lắk", "Số 1, DakLak; Tỉnh Đắk Lắk", "Số 1, Bà Rịa - Vũng Tàu; Tỉnh Bà Rịa-Vũng Tàu",
            "Số 1, thành phố HCM; ''", "TP. Đà Nẵng; ''", "Số 1, TP Đà Nẵng; ''",
            "Số 1, HN; Thành phố Hà Nội", "Số 1, TP.HN; Thành phố Hà Nội", "Số 1, Danang; Thành phố Đà Nẵng",
            "Số 1, BR-VT; Tỉnh Bà Rịa-Vũng Tàu", "Số 1, HCMC; ''"})
    void provincesAreUnderstoodInOtherSpellings(String text, String old) {
        assertThat(read(text).areas().current().isEmpty()).isFalse();
        if (!old.isEmpty()) {
            assertThat(describe(read(text))).contains(old);
        }
    }

    /** An old district is known by its ward when its kind or its name is another one now. */
    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "P. An Thạnh, TP. Thuận An, Bình Dương; Phường An Thạnh, Thành phố Thuận An",
            "P. An Thạnh, TX. Thuận An, Bình Dương; Phường An Thạnh, Thành phố Thuận An",
            "P. Phú Hội, TP. Huế, Thừa Thiên Huế; Phường Phú Hội",
            "Phú Hội, Huế, Thừa Thiên Huế; ''", "Phú Hội, TP. Huế, Thừa Thiên Huế; ''", "P. Không Có, TP. Huế, Thừa Thiên Huế; ''"})
    void aDistrictCanHaveChanged(String text, String ward) {
        assertThat(describe(read(text)).contains("Phường")).isEqualTo(!ward.isEmpty());
        assertThat(describe(read(text))).contains(ward);
    }

    @Test
    void aProvinceIdIsReadOnTheSideOfTheAddress() {
        // 13 was Hải Phòng and is Đà Nẵng now, 14 the other way round.
        assertThat(describe(DIRECTORY.read("12 Lạch Tray, Quận Ngô Quyền, Hải Phòng", 13, null, null)))
                .endsWith("Quận Ngô Quyền, Thành phố Hải Phòng");
        assertThat(describe(DIRECTORY.read("12 Lạch Tray, Hải Phòng", 13, null, null)))
                .startsWith("12 Lạch Tray | Thành phố Hải Phòng");
        assertThat(describe(DIRECTORY.read("12 Lạch Tray, Hải Phòng", 14, null, null)))
                .startsWith("12 Lạch Tray | Thành phố Hải Phòng");
        assertThat(describe(DIRECTORY.read("", 50, null, null))).as("only before the merger").endsWith("Tỉnh Nam Định");
    }

    @Test
    void oldAndNewIdsAreNeverComparedWithEachOther() {
        // District 294 is in Hải Dương, and 14 was Đà Nẵng: before the merger they do not fit together.
        AdminAreas wanted = DIRECTORY.wanted(14, 294, null, true);
        assertThat(wanted.current()).isEmpty();
        assertThat(wanted.old()).allMatch(unit -> unit.name().isEmpty());
        assertThat(DIRECTORY.isOld(50, null, null)).as("Nam Định only exists before the merger").isTrue();
        assertThat(DIRECTORY.isOld(13, null, null)).isFalse();
        assertThat(DIRECTORY.isOld(null, 294, null)).isTrue();
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "197 Trần Phú - Phường 4 - Quận 5 - TP.HCM", "197 Trần Phú, Phường 4, Quận 5, TP.HCM 700000",
            "197 Trần Phú, Phường 4, Quận 5, Sài Gòn"})
    void readsDashesPostalCodesAndOtherNames(String text) {
        assertThat(describe(read(text))).endsWith("Phường 4, Quận 5, Thành phố Hồ Chí Minh");
    }

    @Test
    void theIdsOfTheFileAreUsedToo() {
        assertThat(describe(DIRECTORY.read("Đường DT614", HO_CHI_MINH, QUAN_5, PHUONG_4_QUAN_5))).isEqualTo(
                "Đường DT614 | Phường Chợ Quán, Thành phố Hồ Chí Minh | Phường 4, Quận 5, Thành phố Hồ Chí Minh");
        assertThat(describe(DIRECTORY.read("Số 1, Phường 4, Quận 5, TP.HCM", HO_CHI_MINH, null, null)))
                .as("the text is more precise").startsWith("Số 1 | Phường Chợ Quán");
        assertThat(describe(DIRECTORY.read("Số 1, Hà Nội", HO_CHI_MINH, null, null)))
                .as("the ids are right").isEqualTo("Số 1 | Thành phố Hồ Chí Minh | ");
        assertThat(DIRECTORY.read("", 11, null, PHUONG_4_QUAN_5))
                .as("a ward of another province").isEqualTo(Address.of(""));
        assertThat(describe(DIRECTORY.read("", 11, null, 999_999_999)))
                .as("an unknown ward").isEqualTo(" | Thành phố Hà Nội | Thành phố Hà Nội");
    }

    @Test
    void agreementIsOnlySaidWhenItIsKnown() {
        AdminAreas ward = read("Phường 4, Quận 5, TP.HCM").areas();
        AdminAreas city = DIRECTORY.read("", HO_CHI_MINH, null, null).areas();

        assertThat(ward.agreementWith(DIRECTORY.wanted(HO_CHI_MINH, null, null, false))).isEqualTo(Agreement.SAME);
        assertThat(ward.agreementWith(DIRECTORY.wanted(null, QUAN_5, null, true))).isEqualTo(Agreement.SAME);
        assertThat(ward.agreementWith(DIRECTORY.wanted(null, null, CHO_QUAN, false))).isEqualTo(Agreement.SAME);
        assertThat(ward.agreementWith(DIRECTORY.wanted(11, null, null, false))).isEqualTo(Agreement.DIFFERENT);
        assertThat(city.agreementWith(DIRECTORY.wanted(null, null, CHO_QUAN, false))).as("unknown ward").isEqualTo(Agreement.UNKNOWN);
        assertThat(AdminAreas.UNKNOWN.agreementWith(DIRECTORY.wanted(HO_CHI_MINH, null, null, false))).isEqualTo(Agreement.UNKNOWN);
        // Nothing can be in an area that does not exist, but a place without an area is not known to be elsewhere.
        assertThat(ward.agreementWith(DIRECTORY.wanted(999, null, null, false))).isEqualTo(Agreement.DIFFERENT);
        assertThat(ward.agreementWith(DIRECTORY.wanted(11, null, PHUONG_4_QUAN_5, true))).isEqualTo(Agreement.DIFFERENT);
        assertThat(AdminAreas.UNKNOWN.agreementWith(DIRECTORY.wanted(999, null, null, false))).isEqualTo(Agreement.UNKNOWN);
    }

    @Test
    void theOldProvinceIsOnlyAPartOfTheNewOne() {
        AdminAreas binhDuong = read("Số 1, Bình Dương").areas();

        assertThat(binhDuong.agreementWith(DIRECTORY.wanted(HO_CHI_MINH, null, null, false))).isEqualTo(Agreement.SAME);
        assertThat(binhDuong.agreementWith(DIRECTORY.wanted(HO_CHI_MINH, null, null, true))).isEqualTo(Agreement.DIFFERENT);
    }

    @Test
    void aWardThatWasSplitIsOnlyInItsNewWards() {
        AdminAreas split = read("20 Nguyễn Đình Chiểu, Phường Đa Kao, Quận 1, TP.HCM").areas();

        assertThat(split.current()).extracting(Boundary::fullName).containsExactly("Thành phố Hồ Chí Minh");
        assertThat(split.split()).extracting(Boundary::fullName)
                .containsExactlyInAnyOrder("Phường Sài Gòn", "Phường Tân Định");
        assertThat(split.agreementWith(read("Phường Tân Định, TP.HCM").areas())).isEqualTo(Agreement.UNKNOWN);
        assertThat(split.agreementWith(read("Phường Cầu Ông Lãnh, TP.HCM").areas())).isEqualTo(Agreement.DIFFERENT);
        assertThat(read("Phường Cầu Ông Lãnh, TP.HCM").areas().agreementWith(split)).isEqualTo(Agreement.DIFFERENT);
        AdminAreas another = read("Phường Cầu Ông Lãnh, TP.HCM").areas();
        assertThat(split.compare(another, Boundary.WARD)).isEqualTo(Agreement.DIFFERENT);
        assertThat(read("Phường 4, Quận 5, TP.HCM").areas().split()).isEmpty();
    }
}
