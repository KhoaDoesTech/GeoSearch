package com.geosearch.common.util;

import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class SynonymsTest {

    @AfterEach
    void builtInOnesAgain() {
        Synonyms.use(Synonyms.builtIn());
    }

    private static void use(String... lines) {
        Synonyms.use(Synonyms.read(String.join("\n", lines).getBytes(StandardCharsets.UTF_8)));
    }

    private static String read(String text) {
        return String.join(" ", TextNormalizer.searchWords(text));
    }

    private static String typed(String text) {
        return TextNormalizer.queryWordsOfEach(TextNormalizer.words(text)).stream().flatMap(List::stream)
                .collect(Collectors.joining(" "));
    }

    private static String alternatives(String text) {
        return TextNormalizer.alternatives(TextNormalizer.searchWords(text)).stream()
                .map(TextNormalizer.AccentedWord::plain).collect(Collectors.joining(" "));
    }

    @Test
    void aShortFormIsReadAsWhatItMeans() {
        use("# A comment", "", "  # another, one", "NTĐD => Nhà Thuốc Đông Dương");

        assertThat(read("NTDD Trần Phú")).isEqualTo("nha thuoc dong duong tran phu");
        assertThat(TextNormalizer.accentedSearchWords("ntđd"))
                .isEqualTo(TextNormalizer.accentedWords("nhà thuốc đông dương"));
        assertThat(read("another one")).isEqualTo("another one");
        assertThat(read("bv")).as("the built-in ones are replaced").isEqualTo("bv");
    }

    @Test
    void formsOfOneLineAreTheSame() {
        use("bhs, bách hóa sao, star grocery");

        assertThat(read("BHS")).isEqualTo(read("Bách Hoá Sao")).isEqualTo(read("Star Grocery"))
                .isEqualTo("bach hoa sao");
        assertThat(alternatives("Bách Hoá Sao")).as("while it is typed").isEqualTo("star grocery");
    }

    @Test
    void severalMeaningsFindEachOfThem() {
        use("sài gòn => saigon, sai gon, ho chi minh");

        assertThat(read("Sài Gòn")).as("stays as it is").isEqualTo("sai gon");
        assertThat(alternatives("Hồ Chí Minh")).isEqualTo("sai gon");
        assertThat(alternatives("Saigon Centre")).isEqualTo("sai gon");
        assertThat(alternatives("Sài Gòn")).isEmpty();
        assertThat(alternatives("Hà Nội")).isEmpty();
    }

    @Test
    void theSameShortFormOnTwoLinesHasBothMeanings() {
        use("th => tiểu học", "th => trung học");

        assertThat(read("TH Lê Lợi")).isEqualTo("th le loi");
        assertThat(alternatives("Tiểu học Lê Lợi")).isEqualTo("th");
        assertThat(alternatives("Trung học Lê Lợi")).isEqualTo("th");
    }

    @Test
    void shortFormsInsideOfOthersAreWrittenOutToo() {
        use("bvhm => BV Hoa Mai, TPHCM", "bvhl => BV Hoa Lan", "bv => bệnh viện", "tphcm => TP HCM", "tp => thành phố",
                "hcm => hồ chí minh");

        assertThat(read("bvhl")).isEqualTo(read("Bệnh viện Hoa Lan"));
        assertThat(read("tphcm")).isEqualTo("thanh pho ho chi minh");
        assertThat(alternatives("Bệnh viện Hoa Mai")).isEqualTo("bvhm");
        assertThat(alternatives("Thành phố Hồ Chí Minh")).isEqualTo("bvhm");
    }

    @Test
    void aMeaningThatHasTheShortFormIsNotWrittenTwice() {
        use("mây => mây coffee", "coffee => cà phê");

        assertThat(read("Mây Trần Phú")).isEqualTo("may ca phe tran phu");
        assertThat(read("Mây Coffee Trần Phú")).isEqualTo("may ca phe tran phu");
        assertThat(read("Mây Cà Phê")).isEqualTo("may ca phe");
        assertThat(typed("mây cof")).isEqualTo(typed("mây cà") + " phe").isEqualTo("may ca phe");
    }

    @Test
    void twoLinesThatPointToEachOtherAreTheSame() {
        use("a1 => b1", "b1 => c1", "c1 => a1");

        assertThat(read("a1")).isEqualTo(read("b1")).isEqualTo(read("c1"));
    }

    @Test
    void aLineAndAGroupWithTheSameFormGoTogether() {
        use("hcm => hồ chí minh", "hcm, sài gòn");

        assertThat(read("Sài Gòn")).isEqualTo(read("HCM")).isEqualTo("ho chi minh");
    }

    @Test
    void aUnitNeedsANumberOrANameBehindIt() {
        use("q => quận", "f => phường", "tp => thành phố", "tp bank => tp bank");

        assertThat(read("F5 Q.03")).isEqualTo("phuong 5 quan 3");
        assertThat(TextNormalizer.numberedUnits("f5 q3").stream().map(TextNormalizer.NumberedUnit::kind))
                .containsExactly("phuong", "quan");
        assertThat(read("q")).isEqualTo("q");
        assertThat(read("tp")).isEqualTo("tp");
        assertThat(read("TP Bank")).isEqualTo("tp bank");
        assertThat(read("tp ban")).isEqualTo("tp ban");
        assertThat(read("TP Vinh")).isEqualTo("thanh pho vinh");
        assertThat(read("p5")).as("no line for it").isEqualTo("p5");
    }

    @Test
    void oneNumberCanHaveItsOwnLine() {
        use("q5 => Quận 5");
        assertThat(read("q5")).isEqualTo("quan 5");
        use("q5, quận 5");
        assertThat(read("q5")).isEqualTo(read("Quận 5")).isEqualTo("quan 5");
        use("q => quận", "q5, quận 5, chợ lớn");
        assertThat(read("Chợ Lớn")).isEqualTo(read("Q.5")).isEqualTo("quan 5");
    }

    @ParameterizedTest
    @ValueSource(strings = {"q5, chợ lớn", "chợ lớn, q5", "q 05, chợ lớn", "chợ lớn => q5", "chợ lớn => Q.5"})
    void aNumberedUnitInALineIsReadAsEverywhereElse(String line) {
        use("q => quận", line);

        assertThat(List.of("chợ lớn", "q5", "Q.5", "q 05", "Quận 5")).extracting(SynonymsTest::read)
                .containsOnly(read("quận 5"));
    }

    @Test
    void aLineForANumberedUnitCountsForItsShortForms() {
        use("q => quận", "tp => thành phố", "quận 9 => tp thủ đức", "thủ đức => tp thủ đức");

        assertThat(List.of("Quận 9", "q9", "Q.9", "q 09", "Quận 09", "Thủ Đức", "TP Thủ Đức")).extracting(SynonymsTest::read)
                .containsOnly("thanh pho thu duc");
        assertThat(read("q8")).isEqualTo("quan 8");
        assertThat(read("12 Lê Lợi, Q9, TP.HCM")).isEqualTo("12 le loi thanh pho thu duc thanh pho hcm");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "vincom q9 => plaza đông               | vincom q9, Vincom Q.9, Vincom Quận 09        | plaza dong",
            "phường 12 quận 10 => phường hoà hưng  | P.12, Q.10; p12 q10; Phường 12, Quận 10      | phuong hoa hung",
            "p12 q10 => phường hoà hưng            | P.12, Q.10; Phường 12, Quận 10               | phuong hoa hung",
            "hoa mai pharma, bv hoa mai, hmp       | BV Hoa Mai; Bệnh viện Hoa Mai; HMP           | hoa mai pharma",
            "ubnd p, uỷ ban nhân dân phường        | UBND P. 12; UBND P12; Uỷ ban nhân dân phường 12 | uy ban nhan dan phuong 12",
            "tp vinh, vih => tp vinh               | TP Vinh; Thành phố Vinh; VIH                 | tp vinh",
            "h. nhà bè => quận 7                   | H. Nhà Bè; Huyện Nhà Bè                      | quan 7",
            "lan => lan coffee                     | Lan; Lan Cafe; Lan Coffee; Lan Cà Phê        | lan ca phe",
            "hoa mai => tp hoa mai                 | Hoa Mai; TP Hoa Mai; Thành phố Hoa Mai       | thanh pho hoa mai"})
    void aLineCountsHoweverATextWritesIt(String line, String texts, String words) {
        use("q => quận", "p => phường", "tp => thành phố", "bv => bệnh viện", "coffee, cafe => cà phê", line);

        assertThat(texts.split(texts.contains(";") ? ";" : ", ")).extracting(SynonymsTest::read).containsOnly(words);
    }

    @Test
    void everyFormOfALineFindsThePlacesOfTheOthers() {
        use("q => quận", "tp => thành phố", "quận 2, quận 9, tp thủ đức");

        assertThat(alternatives("Kho TP Thủ Đức").split(" ")).contains("quan", "2", "9");
    }

    @Test
    void aUnitIsWrittenOutInEveryOrderOfALine() {
        use("q, quận", "phường, p");

        assertThat(List.of("q5", "Q.5", "Quận 5")).extracting(SynonymsTest::read).containsOnly("quan 5");
        assertThat(read("P.12")).isEqualTo("phuong 12");
    }

    @Test
    void aFormWithSeveralMeaningsIsReadLikeItsOtherSpellings() {
        use("tp => thành phố", "q => quận", "tp thủ đức => tp thủ đức, quận 2, quận 9");

        assertThat(read("TP Thủ Đức")).isEqualTo(read("Thành phố Thủ Đức")).isEqualTo("thanh pho thu duc");
        assertThat(alternatives("Kho Q.9")).isEqualTo("thanh pho thu duc");
    }

    @Test
    void aFormThatIsPartOfAnotherOneIsNotWrittenTwice() {
        use("coffee => cà phê", "hoa mai, hoa mai center, hmc", "lan, lan anh, lan anh coffee");

        assertThat(List.of("hmc", "Hoa Mai", "Hoa Mai Center")).extracting(SynonymsTest::read)
                .containsOnly("hoa mai center");
        assertThat(List.of("Lan", "Lan Anh", "Lan Anh Coffee")).extracting(SynonymsTest::read)
                .containsOnly("lan anh ca phe");
        use("tp => thành phố", "tp bank => tp bank", "tpb => tp bank");
        assertThat(read("TPB")).isEqualTo(read("TP Bank")).isEqualTo("tp bank");
    }

    @ParameterizedTest
    @CsvSource({
            "cof, ca phe", "moon coffe, moon ca phe", "bvd, benh vien da khoa", "tph, thanh pho ho chi minh",
            "viet, viet", "the, the", "co, co", "tt, tt", "cof moon, cof moon"})
    void theStartOfAShortFormIsReadWhenItIsClear(String text, String words) {
        assertThat(typed(text)).isEqualTo(words);
    }

    @Test
    void anEmptyFileTurnsThemOff() {
        use("");

        assertThat(read("BV Hoa Mai Q5")).isEqualTo("bv hoa mai q5");
        assertThat(typed("cof")).isEqualTo("cof");
    }

    @Test
    void filesOfWindowsCanBeRead() {
        Synonyms.use(Synonyms.read("\uFEFFbv => bệnh viện\r\n".getBytes(StandardCharsets.UTF_8)));
        assertThat(read("bv")).isEqualTo("benh vien");
        Synonyms.use(Synonyms.read("\uFEFFks => khách sạn\r\n".getBytes(StandardCharsets.UTF_16LE)));
        assertThat(read("ks")).isEqualTo("khach san");
    }

    @Test
    void thousandsOfLinesCanStartWithTheSameWord() {
        String lines = IntStream.range(0, 10_000).mapToObj(i -> "nhà thuốc m" + i + "x => hiệu thuốc k" + i + "x\n")
                .collect(Collectors.joining());

        assertTimeout(Duration.ofSeconds(8), () -> use(lines));

        assertThat(read("nha thuoc m9999x")).isEqualTo("hieu thuoc k9999x");
    }

    @Test
    void aLongFileThatIsNoSynonymsFileIsRefused() {
        assertThatThrownBy(() -> use("a".repeat(100_000))).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("line 1");
    }

    @Test
    void aCommaAndANumberSignCanBePartOfAName() {
        use("abc => Ăn\\, Uống", "shop \\#1 => cửa hàng số 1");

        assertThat(read("abc")).isEqualTo("an uong");
        assertThat(read("shop #1")).isEqualTo("cua hang so 1");
    }

    @ParameterizedTest
    @ValueSource(strings = {"a => b => c", "nthm =>", "=> nhà thuốc hoa mai", "nthm => !!!", "?, abc", "bs => bác sĩ # a doctor",
            "nthm = nhà thuốc hoa mai", "nthm -> nhà thuốc hoa mai", "ăn\\, uống"})
    void aWrongLineIsNamed(String line) {
        assertThatThrownBy(() -> use("bv => bệnh viện", line)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("line 2");
    }

    @Test
    void anotherEncodingIsRefused() {
        assertThatThrownBy(() -> Synonyms.read("bv => bệnh viện".getBytes(StandardCharsets.UTF_16LE)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Synonyms.read(new byte[] {'b', 'v', (byte) 0xEA}))
                .hasMessageContaining("UTF-8");
    }

    /** The examples of the comments at the top of the file. */
    @Test
    void theBuiltInFileReadsWhatItSays() {
        assertThat(read("Q.5")).isEqualTo(read("q 05")).isEqualTo(read("Quận 5"));
        assertThat(read("CF Coffee")).isEqualTo("cf ca phe");
        assertThat(alternatives("12 Lê Lợi, TP.HCM").split(" ")).contains("sai", "gon", "saigon", "sg");
    }
}
