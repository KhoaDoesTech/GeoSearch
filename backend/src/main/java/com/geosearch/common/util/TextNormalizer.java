package com.geosearch.common.util;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.LowerCaseFilter;
import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.Tokenizer;
import org.apache.lucene.analysis.miscellaneous.ASCIIFoldingFilter;
import org.apache.lucene.analysis.standard.StandardTokenizer;
import org.apache.lucene.analysis.tokenattributes.CharTermAttribute;

/** Text rules shared by the data and the queries, so that both always match the same way. */
public final class TextNormalizer {

    public static final Analyzer ANALYZER = new Analyzer() {
        @Override
        protected TokenStreamComponents createComponents(String fieldName) {
            Tokenizer source = new StandardTokenizer();
            return new TokenStreamComponents(source, new ASCIIFoldingFilter(new LowerCaseFilter(source)));
        }
    };

    private static final Analyzer ACCENTED = new Analyzer() {
        @Override
        protected TokenStreamComponents createComponents(String fieldName) {
            Tokenizer source = new StandardTokenizer();
            return new TokenStreamComponents(source, new LowerCaseFilter(source));
        }
    };

    /** People leave them out when they type: "McSaomai's" is "mcsaomais", "Cư M'gar" is "cu mgar". */
    private static final String APOSTROPHES = "'\u2018\u2019\u02BC";
    private static final String TONES = "\u0300\u0301\u0303\u0309\u0323";

    /** How a short form is written out, as the words that are compared and with their accents. */
    private record Written(List<String> plain, List<String> accented) {
    }

    // Short forms that people write and type. Those of units only mean one before a number or a name: a single "p" at
    // the end can be the start of a word that is still being typed.
    private static final Map<String, String> NUMBERED_UNITS = Map.of("p", "phuong", "q", "quan");
    private static final Map<String, AccentedWord> ACCENTED_UNITS =
            Map.of("phuong", AccentedWord.of("phường"), "quan", AccentedWord.of("quận"));
    private static final Map<String, Written> UNITS = Map.ofEntries(
            written("p", "phường"), written("q", "quận"), written("tp", "thành phố"), written("tx", "thị xã"));
    private static final Map<String, Written> CITIES = Map.ofEntries(
            written("hcm", "hồ chí minh"), written("tphcm", "thành phố hồ chí minh"), written("hn", "hà nội"));
    /** Other ways to write the same, clear at any place of a text. */
    private static final Map<String, Written> SAME_WORDS = Map.ofEntries(
            written("bv", "bệnh viện"), written("ks", "khách sạn"), written("dh", "đại học"),
            written("kcn", "khu công nghiệp"), written("ubnd", "uỷ ban nhân dân"),
            written("thpt", "trung học phổ thông"), written("ptth", "trung học phổ thông"),
            written("thcs", "trung học cơ sở"), written("dhyd", "đại học y dược"), written("tw", "trung ương"),
            written("cty", "công ty"), written("tmcp", "thương mại cổ phần"), written("pgd", "phòng giao dịch"),
            written("ctcp", "công ty cổ phần"), written("dntn", "doanh nghiệp tư nhân"), written("htx", "hợp tác xã"),
            written("tm", "thương mại"), written("dv", "dịch vụ"), written("tmdv", "thương mại dịch vụ"),
            written("sx", "sản xuất"), written("xnk", "xuất nhập khẩu"),
            written("bvdk", "bệnh viện đa khoa"), written("pkdk", "phòng khám đa khoa"), written("mn", "mầm non"),
            written("chxd", "cửa hàng xăng dầu"), written("vlxd", "vật liệu xây dựng"),
            written("tttm", "trung tâm thương mại"), written("vpcc", "văn phòng công chứng"),
            written("ktx", "ký túc xá"), written("kdc", "khu dân cư"), written("kdt", "khu đô thị"),
            written("nvh", "nhà văn hóa"), written("tyt", "trạm y tế"), written("ttyt", "trung tâm y tế"),
            written("bx", "bến xe"), written("cv", "công viên"), written("gx", "giáo xứ"),
            written("vn", "việt nam"), written("vietnam", "việt nam"),
            // Also while they are being typed, otherwise the results would disappear for some letters.
            written("caf", "cà phê"), written("cafe", "cà phê"), written("cof", "cà phê"),
            written("coff", "cà phê"), written("coffe", "cà phê"), written("coffee", "cà phê"));
    /** A university, but "ĐH 409" is a road. */
    private static final String ALSO_A_ROAD = "dh";
    /** "TP Bank" is no city, also while it is being typed. */
    private static final String BANK = "bank";
    /**
     * "Đ. Lê Lợi", "H.Củ Chi" and "X. Bình Hưng". One letter says little, so it needs its dot, except "Đ". In "J.H. Kim"
     * it belongs to a name.
     */
    private static final Pattern ONE_LETTER_UNIT =
            Pattern.compile("(?iu)(?=[hxdđ])(?<![\\p{L}\\p{N}.&])([hxdđ])([. ]) ?(?=(\\p{N})|\\p{L}[\\p{L}\\p{N}]|\\p{L}$)");

    /** Both are right at the end of these words: "Lê Văn Sỹ" is "Lê Văn Sĩ", "Lê Quý Đôn" is "Lê Quí Đôn". */
    private static final Map<String, String> I_FOR_Y =
            Map.of("hy", "hi", "ky", "ki", "ly", "li", "my", "mi", "sy", "si", "quy", "qui");
    private static final Map<String, String> Y_FOR_I =
            I_FOR_Y.entrySet().stream().collect(Collectors.toMap(Map.Entry::getValue, Map.Entry::getKey));

    private static final Pattern VIETNAMESE_SYLLABLE = Pattern.compile(
            "(ngh|ng|gh|gi|ch|kh|nh|ph|th|tr|qu|[bcdghklmnprstvx])?[aeiouy]{1,3}(ch|nh|ng|[cmnpt])?");

    private TextNormalizer() {
    }

    private static Map.Entry<String, Written> written(String word, String accented) {
        return Map.entry(word, new Written(
                List.of(removeAccents(accented).split(" ")), List.of(accented.split(" "))));
    }

    /**
     * Composes accents because ASCIIFoldingFilter cannot fold combining marks. NFKC also turns full-width letters and
     * digits into the usual ones. Words end up one space apart, without the soft hyphens and zero-width characters that
     * text copied from web pages or Word often has inside them.
     */
    public static String normalize(String text) {
        String composed = Normalizer.normalize(text, Normalizer.Form.NFKC);
        StringBuilder result = new StringBuilder(composed.length());
        boolean separated = false;
        for (int i = 0; i < composed.length(); ) {
            int c = composed.codePointAt(i);
            i += Character.charCount(c);
            if (c <= ' ' || c == 0x7F || Character.isSpaceChar(c)) {
                separated = !result.isEmpty();
            } else if (Character.getType(c) != Character.FORMAT) {
                if (separated) {
                    result.append(' ');
                    separated = false;
                }
                result.appendCodePoint(c);
            }
        }
        return result.toString();
    }

    /**
     * Whether a word without accents can be Vietnamese. Then it is mostly another word than two that are written
     * together: "tu an" is not "tuan". Brands and codes do not look like this.
     */
    public static boolean isSyllable(String word) {
        return VIETNAMESE_SYLLABLE.matcher(word).matches();
    }

    /** "danang" for "da nang", empty when that could be another word. */
    public static Optional<String> inOneWord(String foldedName) {
        String word = foldedName.replaceAll("[ -]", "");
        return word.equals(foldedName) || isSyllable(word) ? Optional.empty() : Optional.of(word);
    }

    /**
     * Without the punctuation that would keep two words together: "Đ.Lê Lợi", "P.Bến Nghé" and "TP.HCM" are how
     * addresses are written, "12,14 Đồng Khởi" has two numbers. A dot between digits stays, so "1.5" is one word.
     * Apostrophes are left out, which keeps their word together.
     */
    private static String separateWords(String text) {
        StringBuilder result = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            boolean betweenDigits = i > 0 && isDigit(text.charAt(i - 1))
                    && i + 1 < text.length() && isDigit(text.charAt(i + 1));
            if (c == ',' || c == ';' || (c == '.' || c == ':' || c == '_') && !betweenDigits) {
                result.append(' ');
            } else if (APOSTROPHES.indexOf(c) < 0) {
                result.append(c);
            }
        }
        return result.toString();
    }

    private static String withFullForms(String text) {
        return withOneLetterUnits(DayStreets.writeOut(text));
    }

    private static String withOneLetterUnits(String text) {
        return ONE_LETTER_UNIT.matcher(text).replaceAll(found -> {
            String letter = found.group(1).toLowerCase(Locale.ROOT);
            boolean dotted = found.group(2).equals(".");
            boolean beforeNumber = found.group(3) != null;
            String unit = switch (letter) {
                case "đ" -> "đường ";
                case "d" -> dotted ? "đường " : null;
                // "H. 12" is an alley.
                case "h" -> dotted && !beforeNumber ? "huyện " : null;
                default -> dotted && !beforeNumber ? "xã " : null;
            };
            return unit == null ? Matcher.quoteReplacement(found.group()) : unit;
        });
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static boolean isNumber(String word) {
        for (int i = 0; i < word.length(); i++) {
            if (!isDigit(word.charAt(i))) {
                return false;
            }
        }
        return !word.isEmpty();
    }

    /**
     * A word with its diacritics. The tone is kept apart, because typing styles put it on different letters: "hòa" and
     * "hoà" are the same word.
     *
     * @param letters with their other marks, such as "ơ" or "đ"
     * @param tones the tone marks, empty without one
     */
    public record AccentedWord(String letters, String tones) {

        public boolean hasAccents() {
            return !tones.isEmpty() || !letters.equals(plain());
        }

        public String plain() {
            return removeAccents(letters);
        }

        /**
         * Whether a place word is this typed word as far as the typed one goes: a missing tone is no difference, and
         * the last word of a query may be unfinished.
         */
        public boolean matches(AccentedWord word, boolean unfinished) {
            return (word.withI().letters.equals(withI().letters) || unfinished && word.letters.startsWith(letters))
                    && (tones.isEmpty() || tones.equals(word.tones));
        }

        /** Written with "i" where "y" is right too: "sĩ" for "sỹ". */
        public AccentedWord withI() {
            String written = I_FOR_Y.get(letters);
            return written == null ? this : new AccentedWord(written, tones);
        }

        public static AccentedWord of(String lowerCaseWord) {
            // Numbers and words without any accent, which are common, need no work.
            if (lowerCaseWord.chars().allMatch(c -> c < 0x80)) {
                return new AccentedWord(lowerCaseWord, "");
            }
            String decomposed = Normalizer.normalize(lowerCaseWord, Normalizer.Form.NFD);
            StringBuilder letters = new StringBuilder(decomposed.length());
            StringBuilder tones = new StringBuilder(1);
            for (int i = 0; i < decomposed.length(); i++) {
                char c = decomposed.charAt(i);
                (TONES.indexOf(c) < 0 ? letters : tones).append(c);
            }
            return new AccentedWord(Normalizer.normalize(letters, Normalizer.Form.NFC), tones.toString());
        }
    }

    /** The words of a text in lower case with their accents, in the same order as {@link #words}. */
    public static List<AccentedWord> accentedWords(String text) {
        return tokens(ACCENTED, normalize(text)).stream().map(AccentedWord::of).toList();
    }

    /** The words of a query with their accents, and only what {@link #withFullForms} writes out. */
    public static List<AccentedWord> typedWords(String text) {
        return tokens(ACCENTED, withFullForms(normalize(text))).stream().map(AccentedWord::of).toList();
    }

    /** The words of {@link #searchWords} with their accents: "Cafe Q.5" has the words "cà", "phê" and "quận" too. */
    public static List<AccentedWord> accentedSearchWords(String text) {
        List<String> accented = tokens(ACCENTED, withFullForms(normalize(text)));
        List<String> plain = accented.stream().map(TextNormalizer::removeAccents).toList();
        return flat(writtenOut(plain, accented, Written::accented)).stream().map(AccentedWord::of).toList();
    }

    /** Lower-case words without accents: "Chợ Phượng" becomes [cho, phuong]. Emoji are tokens too, but not words. */
    public static List<String> words(String text) {
        return tokens(ANALYZER, normalize(text));
    }

    private static List<String> tokens(Analyzer analyzer, String text) {
        List<String> words = new ArrayList<>();
        try (TokenStream stream = analyzer.tokenStream("", separateWords(text))) {
            CharTermAttribute term = stream.addAttribute(CharTermAttribute.class);
            stream.reset();
            while (stream.incrementToken()) {
                String word = term.toString();
                if (word.chars().anyMatch(Character::isLetterOrDigit)) {
                    words.add(word);
                }
            }
            stream.end();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return words;
    }

    /**
     * The words by which places are found and compared: those of {@link #words} with the usual short forms written out.
     * "Q5", "q 5" and "Quận 05" are "quan 5", "TP.HCM" is "thanh pho ho chi minh", "cafe" is "ca phe" and "Đ. Lê Lợi"
     * is "duong le loi".
     */
    public static List<String> searchWords(String text) {
        return flat(searchWordsOfEach(tokens(ANALYZER, withFullForms(normalize(text)))));
    }

    /** The search words that each of these words stands for: [q5, hcm] are [quan, 5] and [ho, chi, minh]. */
    public static List<List<String>> searchWordsOfEach(List<String> words) {
        return writtenOut(words, words, Written::plain);
    }

    /**
     * The words by which a place is found.
     *
     * @param search see {@link #searchWords}
     * @param written the words in their other spelling, empty when there is none: as they are written, because "the co"
     *         is the start of "The Coffee Garden", "bvchoray" is "BV Chợ Rẫy" and "qmart" is "Q Mart". With
     *         "H. Lan" also as it is searched without the dot, "h lan", with "3 Tháng 2" also "3 2", with "Bác Sĩ" also
     *         "bac sy" and with "S1.02" also "s102"
     */
    public record Spellings(List<String> search, List<String> written) {
    }

    public static Spellings spellings(String text) {
        String normalized = normalize(text);
        String inFull = withFullForms(normalized);
        List<String> written = tokens(ANALYZER, normalized);
        List<String> search = flat(searchWordsOfEach(tokens(ANALYZER, inFull)));
        return new Spellings(search, Stream.of(
                        flat(searchWordsOfEach(written)),
                        haveOtherSpelling(written) ? written : List.<String>of(),
                        search.stream().map(TextNormalizer::withOtherI).toList(),
                        search.stream().map(TextNormalizer::withoutDots).toList(),
                        flat(searchWordsOfEach(tokens(ANALYZER, DayStreets.otherForm(inFull)))))
                .filter(words -> !words.equals(search))
                .distinct()
                .flatMap(List::stream)
                .toList());
    }

    private static String withOtherI(String word) {
        return I_FOR_Y.getOrDefault(word, Y_FOR_I.getOrDefault(word, word));
    }

    /** "1.5" is not "15". */
    private static String withoutDots(String word) {
        return Character.isLetter(word.charAt(0)) ? word.replace(".", "") : word;
    }

    private static List<String> flat(List<List<String>> words) {
        return words.stream().flatMap(List::stream).toList();
    }

    /**
     * What each word is written out as.
     *
     * @param words without accents, which decide what is a short form
     * @param kept the same words as they are returned
     */
    private static List<List<String>> writtenOut(
            List<String> words, List<String> kept, Function<Written, List<String>> spelling) {
        List<List<String>> written = new ArrayList<>(words.size());
        for (int i = 0; i < words.size(); i++) {
            String word = words.get(i);
            String previous = i > 0 ? words.get(i - 1) : "";
            String next = i + 1 < words.size() ? words.get(i + 1) : "";
            if (isGluedUnit(word)) {
                List<String> unit = new ArrayList<>(spelling.apply(UNITS.get(word.substring(0, 1))));
                unit.add(withoutLeadingZeros(word.substring(1)));
                written.add(unit);
            } else if (UNITS.containsKey(word) && !next.isEmpty() && !next.equals(BANK)
                    && !(i + 2 == words.size() && next.length() > 2 && BANK.startsWith(next))) {
                written.add(spelling.apply(UNITS.get(word)));
            } else if (isNumber(word)
                    && (NUMBERED_UNITS.containsKey(previous) || NUMBERED_UNITS.containsValue(previous))) {
                written.add(List.of(withoutLeadingZeros(word)));
            } else if (CITIES.containsKey(word)) {
                written.add(spelling.apply(CITIES.get(word)));
            } else if (SAME_WORDS.containsKey(word) && !(word.equals(ALSO_A_ROAD) && isNumber(next))) {
                written.add(spelling.apply(SAME_WORDS.get(word)));
            } else {
                written.add(List.of(kept.get(i)));
            }
        }
        return written;
    }

    private static boolean haveOtherSpelling(List<String> words) {
        for (int i = 0; i < words.size(); i++) {
            boolean beforeName = i + 1 < words.size() && !isNumber(words.get(i + 1));
            if (SAME_WORDS.containsKey(words.get(i)) || beforeName && NUMBERED_UNITS.containsKey(words.get(i))) {
                return true;
            }
        }
        return false;
    }

    /**
     * A district or ward with a number, as "quan" and "5".
     *
     * @param unfinished whether more digits can follow, because it ends the text
     */
    public record NumberedUnit(String kind, String number, boolean unfinished) {
    }

    /**
     * The units with a number that a text names: "q5", "Q.5", "quan 5" and "Quận 05". Their two words only mean
     * something next to each other. With other accents it is another word: "quán 5", "phượng 5".
     */
    public static List<NumberedUnit> numberedUnits(String text) {
        List<String> words = words(text);
        List<AccentedWord> typed = accentedWords(text);
        List<NumberedUnit> units = new ArrayList<>();
        for (int i = 0; i < words.size(); i++) {
            String word = words.get(i);
            if (isGluedUnit(word)) {
                units.add(new NumberedUnit(NUMBERED_UNITS.get(word.substring(0, 1)),
                        withoutLeadingZeros(word.substring(1)), i == words.size() - 1));
            } else if (i + 1 < words.size() && isNumber(words.get(i + 1))) {
                String kind = NUMBERED_UNITS.getOrDefault(word, word);
                AccentedWord written = ACCENTED_UNITS.get(kind);
                if (written != null && (!typed.get(i).hasAccents() || typed.get(i).matches(written, false))) {
                    units.add(new NumberedUnit(kind, withoutLeadingZeros(words.get(i + 1)), i + 2 == words.size()));
                }
            }
        }
        return units;
    }

    public static boolean isGluedUnit(String word) {
        return word.length() > 1 && NUMBERED_UNITS.containsKey(word.substring(0, 1)) && isNumber(word.substring(1));
    }

    private static String withoutLeadingZeros(String number) {
        int start = 0;
        while (start < number.length() - 1 && number.charAt(start) == '0') {
            start++;
        }
        return number.substring(start);
    }

    public static String removeAccents(String text) {
        // Asked for each word again and again.
        if (text.chars().allMatch(c -> c > ' ' && c < 0x7F)) {
            return text;
        }
        char[] input = normalize(text).toCharArray();
        // One character folds to at most four.
        char[] output = new char[input.length * 4];
        int length = ASCIIFoldingFilter.foldToASCII(input, 0, output, 0, input.length);
        return new String(output, 0, length);
    }
}
