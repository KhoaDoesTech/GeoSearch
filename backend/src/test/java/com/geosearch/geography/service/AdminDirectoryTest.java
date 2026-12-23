package com.geosearch.geography.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.geosearch.geography.model.Address;
import com.geosearch.geography.model.AdminAreas;
import com.geosearch.support.SampleData;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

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
            "197 Trần Phú, Phường 4, Quận 5, Hồ Chí Minh, 700000, Vietnam"})
    void readsAnOldAddressHoweverItIsWritten(String text) {
        assertThat(describe(read(text))).isEqualTo("197 Trần Phú | Phường Chợ Quán, Thành phố Hồ Chí Minh"
                + " | Phường 4, Quận 5, Thành phố Hồ Chí Minh");
        assertThat(read(text).old()).isTrue();
        assertThat(read(text).text()).isEqualTo(text);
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

    @Test
    void readsANewAddress() {
        Address address = read("Số 1, Phường Chương Mỹ, Hà Nội");

        assertThat(describe(address)).as("its wards came from two districts")
                .isEqualTo("Số 1 | Phường Chương Mỹ, Thành phố Hà Nội | Thành phố Hà Nội");
        assertThat(address.old()).isFalse();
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
    @CsvSource(delimiter = ';', value = {"''", "' , '", "Đường DT719", "Nguyễn Văn Linh", "Điện Biên", "12 Hòa Bình",
            "Số 5, Đường Hà Nội", "Phường 4, Quận 5", "Việt Nam", "700000"})
    void anAddressWithoutAProvinceStaysAsItIs(String text) {
        assertThat(read(text)).isEqualTo(Address.of(text));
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
            "Số 1, Đăk Lăk; Tỉnh Đắk Lắk", "Số 1, DakLak; ''", "Số 1, Bà Rịa - Vũng Tàu; Tỉnh Bà Rịa-Vũng Tàu",
            "Số 1, thành phố HCM; ''", "TP. Đà Nẵng; ''", "Số 1, TP Đà Nẵng; ''",
            "Số 1, HN; Thành phố Hà Nội", "Số 1, TP.HN; Thành phố Hà Nội"})
    void provincesAreUnderstoodInOtherSpellings(String text, String old) {
        assertThat(read(text).areas().current().isEmpty()).isEqualTo(text.contains("DakLak"));
        if (!old.isEmpty()) {
            assertThat(describe(read(text))).contains(old);
        }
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
        assertThat(describe(DIRECTORY.read("Đường DT719", HO_CHI_MINH, QUAN_5, PHUONG_4_QUAN_5))).isEqualTo(
                "Đường DT719 | Phường Chợ Quán, Thành phố Hồ Chí Minh | Phường 4, Quận 5, Thành phố Hồ Chí Minh");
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

        assertThat(ward.agreementWith(DIRECTORY.wanted(HO_CHI_MINH, null, null, false))).isEqualTo(1);
        assertThat(ward.agreementWith(DIRECTORY.wanted(null, QUAN_5, null, true))).isEqualTo(1);
        assertThat(ward.agreementWith(DIRECTORY.wanted(null, null, CHO_QUAN, false))).isEqualTo(1);
        assertThat(ward.agreementWith(DIRECTORY.wanted(11, null, null, false))).isZero();
        assertThat(city.agreementWith(DIRECTORY.wanted(null, null, CHO_QUAN, false))).as("unknown ward").isNull();
        assertThat(AdminAreas.UNKNOWN.agreementWith(DIRECTORY.wanted(HO_CHI_MINH, null, null, false))).isNull();
        // Nothing can be in an area that does not exist, but a place without an area is not known to be elsewhere.
        assertThat(ward.agreementWith(DIRECTORY.wanted(999, null, null, false))).isZero();
        assertThat(ward.agreementWith(DIRECTORY.wanted(11, null, PHUONG_4_QUAN_5, true))).isZero();
        assertThat(AdminAreas.UNKNOWN.agreementWith(DIRECTORY.wanted(999, null, null, false))).isNull();
    }

    @Test
    void theOldProvinceIsOnlyAPartOfTheNewOne() {
        AdminAreas binhDuong = read("Số 1, Bình Dương").areas();

        assertThat(binhDuong.agreementWith(DIRECTORY.wanted(HO_CHI_MINH, null, null, false))).isEqualTo(1);
        assertThat(binhDuong.agreementWith(DIRECTORY.wanted(HO_CHI_MINH, null, null, true))).isZero();
    }
}
