package com.geosearch.common.util;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.LowerCaseFilter;
import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.Tokenizer;
import org.apache.lucene.analysis.miscellaneous.ASCIIFoldingFilter;
import org.apache.lucene.analysis.standard.StandardTokenizer;
import org.apache.lucene.analysis.tokenattributes.CharTermAttribute;

/** Text rules shared by the data and the queries, so that both always match the same way. */
public final class TextNormalizer {

    /** Splits text into lower-case words without accents. */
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

    /** People leave them out when they type: "McDonald's" is "mcdonalds", "Cư M'gar" is "cu mgar". */
    private static final String APOSTROPHES = "'\u2018\u2019\u02BC";
    /** The combining marks of the five tones. */
    private static final String TONES = "\u0300\u0301\u0303\u0309\u0323";

    // Short forms that people write and type. Those of units only mean one before a number or a name: a single "p" can
    // be the start of a word that is still being typed.
    private static final Map<String, String> NUMBERED_UNITS = Map.of("p", "phuong", "q", "quan");
    private static final Map<String, List<String>> NAMED_UNITS =
            Map.of("tp", List.of("thanh", "pho"), "tx", List.of("thi", "xa"));
    private static final Map<String, List<String>> CITIES = Map.of("hcm", List.of("ho", "chi", "minh"),
            "tphcm", List.of("thanh", "pho", "ho", "chi", "minh"), "hn", List.of("ha", "noi"));

    private TextNormalizer() {
    }

    /**
     * Composes accents because ASCIIFoldingFilter cannot fold combining marks. NFKC also turns full-width letters and
     * digits into the usual ones. Words end up one space apart, without the soft hyphens and zero-width characters that
     * text copied from web pages or Word often has inside them.
     */
    private static String normalize(String text) {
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
            return !tones.isEmpty() || !letters.equals(removeAccents(letters));
        }

        /**
         * Whether a place word is this typed word as far as the typed one goes: a missing tone is no difference, and
         * the last word of a query may be unfinished.
         */
        public boolean matches(AccentedWord word, boolean unfinished) {
            return (unfinished ? word.letters.startsWith(letters) : word.letters.equals(letters))
                    && (tones.isEmpty() || tones.equals(word.tones));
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
        return tokens(ACCENTED, text).stream().map(AccentedWord::of).toList();
    }

    /** Lower-case words without accents: "Chợ Phượng" becomes [cho, phuong]. Emoji are tokens too, but not words. */
    public static List<String> words(String text) {
        return tokens(ANALYZER, text);
    }

    private static List<String> tokens(Analyzer analyzer, String text) {
        List<String> words = new ArrayList<>();
        try (TokenStream stream = analyzer.tokenStream("", separateWords(normalize(text)))) {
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
     * "Q5", "q 5" and "Quận 05" are "quan 5", "TP.HCM" is "thanh pho ho chi minh".
     */
    public static List<String> searchWords(String text) {
        List<String> split = withoutGluedUnits(words(text));
        List<String> written = new ArrayList<>(split.size() + 4);
        for (int i = 0; i < split.size(); i++) {
            String word = split.get(i);
            String previous = i > 0 ? split.get(i - 1) : "";
            String next = i + 1 < split.size() ? split.get(i + 1) : "";
            if (NUMBERED_UNITS.containsKey(word) && isNumber(next)) {
                written.add(NUMBERED_UNITS.get(word));
            } else if (NAMED_UNITS.containsKey(word) && !next.isEmpty()) {
                written.addAll(NAMED_UNITS.get(word));
            } else if (isNumber(word)
                    && (NUMBERED_UNITS.containsKey(previous) || NUMBERED_UNITS.containsValue(previous))) {
                written.add(withoutLeadingZeros(word));
            } else if (CITIES.containsKey(word)) {
                written.addAll(CITIES.get(word));
            } else {
                written.add(word);
            }
        }
        return written;
    }

    /** "q5" as "q" and "5". */
    private static List<String> withoutGluedUnits(List<String> words) {
        List<String> split = new ArrayList<>(words.size() + 1);
        for (String word : words) {
            if (word.length() > 1 && NUMBERED_UNITS.containsKey(word.substring(0, 1)) && isNumber(word.substring(1))) {
                split.add(word.substring(0, 1));
                split.add(word.substring(1));
            } else {
                split.add(word);
            }
        }
        return split;
    }

    private static String withoutLeadingZeros(String number) {
        int start = 0;
        while (start < number.length() - 1 && number.charAt(start) == '0') {
            start++;
        }
        return number.substring(start);
    }

    public static String removeAccents(String text) {
        char[] input = normalize(text).toCharArray();
        // One character folds to at most four.
        char[] output = new char[input.length * 4];
        int length = ASCIIFoldingFilter.foldToASCII(input, 0, output, 0, input.length);
        return new String(output, 0, length);
    }
}
