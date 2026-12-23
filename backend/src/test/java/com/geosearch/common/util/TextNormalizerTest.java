package com.geosearch.common.util;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class TextNormalizerTest {

    @Test
    void wordsIgnoreCaseAndAccents() {
        assertThat(TextNormalizer.words("Đường ĐT 45, Chợ PHƯỢNG 36/B")).containsExactly(
                "duong", "dt", "45", "cho", "phuong", "36", "b");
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
    void removeAccentsKeepsPunctuationAndCase() {
        assertThat(TextNormalizer.removeAccents(" 197/3 Trần Phú, Quận 5 & Đ.A")).isEqualTo("197/3 Tran Phu, Quan 5 & D.A");
        assertThat(TextNormalizer.removeAccents("")).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({
            "q5,                quan 5",
            "Q.05,              quan 5",
            "p4 q5,             phuong 4 quan 5",
            "'P.4, Q.5, TP.HCM', phuong 4 quan 5 thanh pho ho chi minh",
            "tphcm,             thanh pho ho chi minh",
            "long chau hcm,     long chau ho chi minh",
            "TP Đà Nẵng,        thanh pho da nang",
            "HN,                ha noi",
            "p,                 p",
            "tp,                tp",
            "số 5 lê lợi,       so 5 le loi"})
    void shortFormsAreWrittenOutInSearchWords(String text, String words) {
        assertThat(TextNormalizer.searchWords(text)).containsExactly(words.split(" "));
    }
}
