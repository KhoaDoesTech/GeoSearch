package com.geosearch.common.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.util.Random;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class TextNormalizerTest {

    @Test
    void wordsIgnoreCaseAndAccents() {
        assertThat(TextNormalizer.words("Đường ĐT 45, Chợ PHƯỢNG 18/C")).containsExactly(
                "duong", "dt", "45", "cho", "phuong", "18", "c");
    }

    @Test
    void wordsUnderstandCombiningAccentsAndControlCharacters() {
        assertThat(TextNormalizer.words("cho\u031b\u0323\u001ephươ\u0323ng\u00a0")).containsExactly("cho", "phuong");
    }

    @Test
    void invisibleCharactersInsideWordsAndFullWidthFormsAreIgnored() {
        assertThat(TextNormalizer.words("Phư\u00adờng Bến\u200dNghé Hà\u2060Nội")).containsExactly(
                "phuong", "bennghe", "hanoi");
        assertThat(TextNormalizer.words("Ｑ５ Chợ")).containsExactly("q5", "cho");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " \t\n", "!@#$%^&*()", "\"~\\", "\u200b", "\ud83d"})
    void textWithoutLettersOrDigitsHasNoWords(String text) {
        assertThat(TextNormalizer.words(text)).isEmpty();
    }

    @Test
    void abbreviationsAreSeparateWordsButNumbersStayWhole() {
        assertThat(TextNormalizer.words("Đ.Lê Lợi, P.Bến Nghé, TP.HCM, PK.BS.An, Số:5, long_chau"))
                .containsExactly("d", "le", "loi", "p", "ben", "nghe", "tp", "hcm", "pk", "bs", "an", "so", "5",
                        "long", "chau");
        assertThat(TextNormalizer.words("Km 1.5, St.2")).containsExactly("km", "1.5", "st", "2");
    }

    @Test
    void apostrophesInsideWordsAreIgnored() {
        assertThat(TextNormalizer.words("Pizza 7T's, McSaomai\u2019s, Cư M\u2018gar 'Kho' 5'"))
                .containsExactly("pizza", "7ts", "mcsaomais", "cu", "mgar", "kho", "5");
    }

    @Test
    void numbersInAListAreSeparateWords() {
        assertThat(TextNormalizer.words("12,14 Đồng Khởi, Lô 12;13"))
                .containsExactly("12", "14", "dong", "khoi", "lo", "12", "13");
    }

    @Test
    void removeAccentsKeepsPunctuationAndCase() {
        assertThat(TextNormalizer.removeAccents(" 197/3 Trần Phú, Quận 5 & Đ.A")).isEqualTo("197/3 Tran Phu, Quan 5 & D.A");
        assertThat(TextNormalizer.removeAccents(" Tran  Phu ")).isEqualTo("Tran Phu");
        assertThat(TextNormalizer.removeAccents("")).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({
            "q5,                quan 5",
            "Q.05,              quan 5",
            "Phường 04 Quận 05, phuong 4 quan 5",
            "Số 04,             so 04",
            "p4 q5,             phuong 4 quan 5",
            "'P.4, Q.5, TP.HCM', phuong 4 quan 5 thanh pho ho chi minh",
            "tphcm,             thanh pho ho chi minh",
            "sao mai hcm,     sao mai ho chi minh",
            "TP Đà Nẵng,        thanh pho da nang",
            "HN,                ha noi",
            "BV Chợ Rẫy,        benh vien cho ray",
            "CTY TNHH An Phú,   cong ty tnhh an phu",
            "PGD Tân Bình,      phong giao dich tan binh",
            "BX Miền Đông,      ben xe mien dong",
            "KS Rex,            khach san rex",
            "THPT Lê Quý Đôn,   trung hoc pho thong le quy don",
            "Moonlake Coffee,  moonlake ca phe",
            "cafe,              ca phe",
            "p,                 p",
            "tp,                tp",
            "Đ. Lê Lợi,         duong le loi",
            "Đ Lê Lợi,          duong le loi",
            "d.le loi,          duong le loi",
            "Đ.3/2,             duong 3 thang 2",
            "285 3/2,           285 3 2",
            "3/2,               3 2",
            "Ba Tháng Hai,      3 thang 2",
            "30 tháng Tư,       30 thang 4",
            "CMT8,              cach mang thang 8",
            "285 cmt 8,         285 cach mang thang 8",
            "Cách Mạng Tháng Tám, cach mang thang 8",
            "cach mang thang tam, cach mang thang 8",
            "72/3/2 Lê Lợi,     72 3 2 le loi",
            "5/2 Lê Lợi,        5 2 le loi",
            "3/2A Lê Lợi,       3 2a le loi",
            "3/2 Trần Phú,      3 2 tran phu",
            "12 Đường 3-2 Trần Phú, 12 duong 3 thang 2 tran phu",
            "3-2 Trần Phú,      3 2 tran phu",
            "285 3/2 P.12,      285 3 2 phuong 12",
            "Bệnh viện 30-4,    benh vien 30 4",
            "Đường 30/04 (nối dài), duong 30 thang 4 noi dai",
            "8/20 Lê Lợi,       8 20 le loi",
            "ba tháng,          ba thang",
            "TT Thương Mại,     tt thuong mai",
            "tp ban,            tp ban",
            "TP Ban Mê Thuột,   thanh pho ban me thuot",
            "Hẻm 3/2 Lê Lợi,    hem 3 2 le loi",
            "Đường 23/3,        duong 23 thang 3",
            "Đường 35/2,        duong 35 2",
            "Đường 30/0,        duong 30 0",
            "Đường 0/5,         duong 0 5",
            "tp ba,             thanh pho ba",
            "H. Củ Chi,         huyen cu chi",
            "X.Bình Hưng,       xa binh hung",
            "h. c,              huyen c",
            "H. 12 Lê Lợi,      h 12 le loi",
            "J.H. Kim,          j h kim",
            "H&M,               h m",
            "d le loi,          d le loi",
            "tp bank,           tp bank",
            "số 5 lê lợi,       so 5 le loi"})
    void shortFormsAreWrittenOutInSearchWords(String text, String words) {
        assertThat(TextNormalizer.searchWords(text)).containsExactly(words.split(" "));
    }

    /** Every key that is pressed sends a search, so the text can end anywhere. */
    @Test
    void anyTextCanBeRead() {
        String[] pieces = {"đường ", "Đ. ", "phố ", "0", "3", "30", "12", "/", "-", ".", ",", " ", "cmt", "tháng ",
                "cách mạng ", "tám", "q", "P.", "tp ", "TP.HCM", "bv ", "h.", "'", "\u0301", "\uD83D\uDE00", "\uD83D", "K82", "QL1A"};
        Random random = new Random(1);
        for (int i = 0; i < 20_000; i++) {
            String text = random.ints(1 + random.nextInt(7), 0, pieces.length).mapToObj(piece -> pieces[piece])
                    .collect(Collectors.joining());
            assertThatCode(() -> {
                TextNormalizer.typedWords(text);
                TextNormalizer.spellings(text);
                TextNormalizer.accentedSearchWords(text);
                DayStreets.writeOutAll(text);
            }).as(text).doesNotThrowAnyException();
        }
    }

    @Test
    void aTextWithAnotherSpellingIsKeptAsItIsWritten() {
        assertThat(TextNormalizer.spellings("Tạp Hoá H. Lan").written()).containsExactly("tap", "hoa", "h", "lan");
        assertThat(TextNormalizer.spellings("Coffee Đ. Láng").written())
                .containsExactly("ca", "phe", "d", "lang", "coffee", "d", "lang");
        assertThat(TextNormalizer.spellings("The Coffee Garden").written()).containsExactly("the", "coffee", "garden");
        assertThat(TextNormalizer.spellings("Đường 3 Tháng 2").written()).containsExactly("duong", "3", "2");
        assertThat(TextNormalizer.spellings("Đường 3/2").written()).containsExactly("duong", "3", "2");
        assertThat(TextNormalizer.spellings("Bệnh viện 30-4").written())
                .containsExactly("benh", "vien", "30", "thang", "4");
        assertThat(TextNormalizer.spellings("Bác Sĩ Quý").written()).containsExactly("bac", "sy", "qui");
        assertThat(TextNormalizer.spellings("Tòa S1.02").written()).containsExactly("toa", "s102");
        assertThat(TextNormalizer.spellings("Km 1.5").written()).as("not 15").isEmpty();
        assertThat(TextNormalizer.spellings("3/2 Trần Phú").written()).isEmpty();
        assertThat(TextNormalizer.spellings("Hẻm 3/2").written()).isEmpty();
        assertThat(TextNormalizer.spellings("30/4 Xa Lộ Hà Nội").written()).isEmpty();
        assertThat(TextNormalizer.spellings("Nhà Thuốc Hoa Mai").written()).isEmpty();
    }

    @Test
    void shortFormsHaveTheirAccents() {
        assertThat(TextNormalizer.accentedSearchWords("Cafe Sữa, Q.5, Đ. Lê Lợi")).isEqualTo(
                TextNormalizer.accentedWords("cà phê sữa quận 5 đường lê lợi"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "q5                       | quan 5 unfinished",
            "Quận 05, TP.HCM          | quan 5",
            "p.4 q.5                  | phuong 4, quan 5 unfinished",
            "nha thuoc phuong 12 gia  | phuong 12",
            "quân 5                   | quan 5 unfinished",
            "quán ăn quận 5           | quan 5 unfinished",
            "quán 5                   | ''",
            "phượng 4                 | ''",
            "quan an 5                | ''",
            "quan                     | ''",
            "tl963                    | ''",
    })
    void unitsWithANumberAreRecognised(String text, String units) {
        assertThat(TextNormalizer.numberedUnits(text).stream()
                .map(unit -> unit.kind() + " " + unit.number() + (unit.unfinished() ? " unfinished" : ""))
                .collect(Collectors.joining(", "))).isEqualTo(units);
    }
}
