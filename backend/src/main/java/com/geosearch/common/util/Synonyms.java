package com.geosearch.common.util;

import com.geosearch.common.util.TextNormalizer.AccentedWord;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.text.ParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.apache.lucene.analysis.synonym.SolrSynonymParser;
import org.apache.lucene.analysis.synonym.SynonymMap;
import org.apache.lucene.util.CharsRef;
import org.apache.lucene.util.CharsRefBuilder;

/**
 * The short forms and synonyms of a file in the format of Solr, read by the parser of Lucene. Places and queries are
 * read with the same ones, so there is one set for the whole server, chosen before the first place is read.
 *
 * <p>A form with one meaning is written out in places and queries: "bv" is "bệnh viện". A form with several, as
 * {@code sài gòn => sài gòn, hồ chí minh}, stays as it is, and the places that have one of them are also found by it.
 *
 * <p>A text is read in two steps, and so are the lines themselves: first the short forms of one word and the units with
 * a number, then the phrases. So "bv hoa mai" and "vincom q9" in a line count however a text writes them.
 */
public final class Synonyms {

    private static final String BUILT_IN = "/synonyms.txt";
    private static final String BYTE_ORDER_MARK = "\uFEFF";
    /** What the parser would take for words, or for nothing. */
    private static final Map<Pattern, String> MISTAKES = Map.of(
            Pattern.compile("(?!#)(?:=>.*|.*=>)"), "one side of => is empty",
            Pattern.compile("(?!#).*\\s#.*"), "a comment needs a line of its own, and a # inside a name is "
                    + "written \\#",
            Pattern.compile("(?!#)(?!.*=>)(?:[^,\\\\]|\\\\.)++"), "it needs => or a comma");

    /** Their short forms only mean one before a number or a name: "p" at the end can be the start of any word. */
    private static final Set<List<String>> UNITS = Set.of(List.of("phuong"), List.of("quan"), List.of("thanh", "pho"),
            List.of("thi", "xa"), List.of("thi", "tran"), List.of("huyen"), List.of("xa"), List.of("tinh"),
            List.of("duong"));
    /** Most addresses have one of them, and nobody looks for it by the letters of the short form. */
    private static final Set<List<String>> CITIES = Set.of(List.of("ha", "noi"), List.of("ho", "chi", "minh"),
            List.of("thanh", "pho", "ho", "chi", "minh"));
    /** A university, but "ĐH 409" is a road. */
    private static final String ALSO_A_ROAD = "dh";
    private static final int MIN_UNFINISHED_LENGTH = 3;

    private static volatile Synonyms current;

    /** Words with their accents, and as they are compared. */
    record Form(List<String> plain, List<String> accented) {

        private static Form of(List<String> accented) {
            return new Form(accented.stream().map(TextNormalizer::removeAccents).toList(), accented);
        }

        private static Form joined(List<Form> forms) {
            return new Form(forms.stream().flatMap(form -> form.plain.stream()).toList(),
                    forms.stream().flatMap(form -> form.accented.stream()).toList());
        }

        private Form part(int from, int to) {
            return new Form(plain.subList(from, to), accented.subList(from, to));
        }
    }

    /** @param output the same as the input for words that stay as they are */
    private record Rule(Form input, Form output) {

        private boolean isKept() {
            return input.plain.equals(output.plain);
        }

        private int length() {
            return input.plain.size();
        }

        /** Where the output has the input, as in "hoa mai => hoa mai center". Negative when it has not. */
        private int inside() {
            return Collections.indexOfSubList(output.plain, input.plain);
        }

        private boolean needsNext() {
            return length() == 1 && (input.plain.getFirst().length() == 1 || UNITS.contains(output.plain));
        }
    }

    private record Found(int position, Rule rule) {
    }

    /** Values by several words, found in a text by its words. A file can have thousands that start with the same one. */
    private static final class ByWords<V> {

        private final Map<List<String>, V> values = new HashMap<>();
        /** By the first word, the longest first. */
        private final Map<String, SortedSet<Integer>> lengths = new HashMap<>();

        private V get(List<String> words) {
            return values.get(words);
        }

        private void put(List<String> words, V value) {
            values.put(words, value);
            lengths.computeIfAbsent(words.getFirst(), first -> new TreeSet<>(Comparator.reverseOrder()))
                    .add(words.size());
        }

        /** Those of the words that begin at this position. */
        private Stream<V> at(List<String> words, int position) {
            return lengths.getOrDefault(words.get(position), Collections.emptySortedSet()).stream()
                    .filter(length -> position + length <= words.size())
                    .map(length -> values.get(words.subList(position, position + length)))
                    .filter(Objects::nonNull);
        }
    }

    /** Of one word. */
    private final Map<String, Rule> shortForms = new HashMap<>();
    /** The others and what stays as it is. */
    private final ByWords<Rule> phrases = new ByWords<>();
    /** What stays as it is, by its first word, the longest first. */
    private final Map<String, List<Rule>> kept = new HashMap<>();
    /** By the words that a place has: others that find it. */
    private final ByWords<List<Form>> alternatives = new ByWords<>();
    /** By the start of a short form that is still being typed: "cof" can only become "coffee". */
    private final Map<String, Rule> unfinished = new HashMap<>();

    private Synonyms(Lines lines) {
        List<Rule> phrasesOfLines = new ArrayList<>();
        List<Rule> keptOfLines = new ArrayList<>();
        lines.meanings().forEach((input, output) -> {
            Rule rule = new Rule(lines.forms.get(input), output);
            if (rule.isKept()) {
                keptOfLines.add(rule);
            } else if (rule.length() == 1 && rule.inside() < 0) {
                shortForms.put(input.getFirst(), rule);
            } else {
                phrasesOfLines.add(rule);
            }
        });
        // "q5" is a phrase of two words when "q" is "quận".
        List.copyOf(shortForms.keySet()).stream().filter(word -> gluedUnit(word) != null)
                .forEach(word -> phrasesOfLines.add(shortForms.remove(word)));
        // With "tp hồ chí minh, sgn => tp hồ chí minh", the text "Thành phố Hồ Chí Minh" means the same.
        keptOfLines.forEach(rule -> phrasesOfLines.add(new Rule(inStepOne(rule.input), rule.input)));
        keptOfLines.forEach(rule -> {
            addPhrase(rule);
            kept.computeIfAbsent(rule.input.plain.getFirst(), first -> new ArrayList<>()).add(rule);
        });
        kept.values().forEach(rules -> rules.sort(Comparator.comparingInt(Rule::length).reversed()));
        List.copyOf(shortForms.values()).forEach(rule -> shortForms.put(rule.input.plain.getFirst(),
                new Rule(rule.input, Form.joined(withShortForms(rule.output, Set.copyOf(rule.input.plain), false)))));

        phrasesOfLines.stream().flatMap(rule -> Stream.of(
                        new Rule(inStepOne(rule.input), inStepOne(rule.output)),
                        new Rule(beforeNumber(rule.input), beforeNumber(rule.output))))
                .filter(rule -> !rule.isKept()).forEach(this::addPhrase);
        List<Rule> written = phrases.values.values().stream().filter(rule -> !rule.isKept())
                .map(rule -> new Rule(rule.input, Form.joined(
                        withPhrases(List.of(rule.output), Set.of(rule.input.plain), false)))).toList();
        written.forEach(rule -> {
            phrases.put(rule.input.plain, rule);
            if (rule.length() > 1) {
                addAlternative(rule.output, rule.input);
            }
        });
        lines.several().forEach((input, outputs) -> {
            Form form = read(lines.forms.get(input));
            outputs.stream().map(output -> read(lines.forms.get(output)))
                    .filter(output -> !output.plain.equals(form.plain))
                    .forEach(output -> addAlternative(output, form));
        });
        addUnfinished();
    }

    /** Of two lines for the same words, the first counts. */
    private void addPhrase(Rule rule) {
        if (phrases.get(rule.input.plain) == null) {
            phrases.put(rule.input.plain, rule);
        }
    }

    private void addAlternative(Form ofPlace, Form words) {
        if (alternatives.get(ofPlace.plain) == null) {
            alternatives.put(ofPlace.plain, new ArrayList<>());
        }
        alternatives.get(ofPlace.plain).add(words);
    }

    private Form inStepOne(Form form) {
        return Form.joined(withShortForms(form, Set.of(), false));
    }

    /** The "p" of "ubnd p" is only a ward when something follows it. */
    private Form beforeNumber(Form form) {
        Form longer = Form.joined(List.of(form, Form.of(List.of("1"))));
        return form.plain.size() == 1 ? inStepOne(form)
                : Form.joined(withShortForms(longer, Set.of(), false).subList(0, form.plain.size()));
    }

    private Form read(Form form) {
        return Form.joined(writtenOut(form, false));
    }

    /**
     * What each word is written out as. When several words stand for something together, the first one has all of it.
     *
     * @param typed whether the last word can be the start of a short form
     */
    List<Form> writtenOut(Form text, boolean typed) {
        return withPhrases(withShortForms(text, Set.of(), typed), Set.of(), typed);
    }

    /** @param open the short forms whose own meaning this is, empty when all meanings are written out already */
    private List<Form> withShortForms(Form text, Set<String> open, boolean typed) {
        List<String> words = text.plain;
        List<Form> written = new ArrayList<>(words.size());
        while (written.size() < words.size()) {
            int i = written.size();
            String word = words.get(i);
            int kept = keptAt(words, i);
            Rule rule = kept > 0 || open.contains(word) ? null : shortFormAt(words, i);
            if (kept > 0) {
                IntStream.range(i, i + kept).forEach(each -> written.add(text.part(each, each + 1)));
            } else if (rule != null) {
                written.add(open.isEmpty() ? rule.output : Form.joined(withShortForms(rule.output,
                        Stream.concat(open.stream(), Stream.of(word)).collect(Collectors.toSet()), false)));
            } else if (gluedUnit(word) != null) {
                written.add(gluedUnit(word));
            } else if (i > 0 && TextNormalizer.isNumber(word) && isUnit(words.get(i - 1))) {
                written.add(Form.of(List.of(TextNormalizer.withoutLeadingZeros(word))));
            } else {
                written.add(text.part(i, i + 1));
            }
        }
        if (typed && !words.isEmpty() && written.getLast().plain.equals(List.of(words.getLast()))
                && unfinished.containsKey(words.getLast())) {
            written.set(written.size() - 1, unfinished.get(words.getLast()).output);
        }
        return written;
    }

    /** How many words stay as they are. "tp ban" can become "tp bank", but "tp vinh" is complete. */
    private int keptAt(List<String> words, int position) {
        for (Rule rule : kept.getOrDefault(words.get(position), List.of())) {
            if (isAt(rule.input.plain, words, position)) {
                return rule.length();
            }
            if (isBegun(rule.input.plain, words, position)
                    && !rule.input.plain.contains(words.getLast())) {
                return words.size() - position;
            }
        }
        return 0;
    }

    private Rule shortFormAt(List<String> words, int position) {
        Rule rule = shortForms.get(words.get(position));
        if (rule == null || position + 1 == words.size()) {
            return rule == null || rule.needsNext() ? null : rule;
        }
        return words.get(position).equals(ALSO_A_ROAD) && TextNormalizer.isNumber(words.get(position + 1)) ? null : rule;
    }

    /** @param open the phrases whose own meaning this is, empty when all meanings are written out already */
    private List<Form> withPhrases(List<Form> written, Set<List<String>> open, boolean typed) {
        List<Found> found = phrasesIn(Form.joined(written).plain, open, typed);
        if (found.isEmpty()) {
            return written;
        }
        List<Form> result = new ArrayList<>(written.size());
        Iterator<Found> rest = found.iterator();
        Found next = rest.next();
        int position = 0;
        int end = 0;
        for (Form word : written) {
            List<Form> parts = new ArrayList<>();
            for (int i = 0; i < word.plain.size(); i++, position++) {
                if (next != null && next.position == position) {
                    Rule rule = next.rule;
                    parts.add(open.isEmpty() ? rule.output : Form.joined(withPhrases(List.of(rule.output),
                            Stream.concat(open.stream(), Stream.of(rule.input.plain)).collect(Collectors.toSet()), false)));
                    end = position + rule.length();
                    next = rest.hasNext() ? rest.next() : null;
                } else if (position >= end) {
                    parts.add(word.part(i, i + 1));
                }
            }
            result.add(Form.joined(parts));
        }
        return result;
    }

    private List<Found> phrasesIn(List<String> words, Set<List<String>> open, boolean typed) {
        List<Found> found = new ArrayList<>();
        for (int i = 0; i < words.size(); ) {
            int position = i;
            Rule rule = phrases.at(words, i)
                    .filter(each -> !open.contains(each.input.plain)
                            && (position + each.length() < words.size() || !each.needsNext()))
                    .findFirst().orElse(null);
            if (rule == null) {
                i++;
                continue;
            }
            List<String> output = rule.output.plain;
            int inside = rule.inside();
            // With "hoa mai => hoa mai center", the text "Hoa Mai Center" has its center already.
            if (inside >= 0 && isAt(output, words, i - inside)) {
                i += output.size() - inside;
            } else if (typed && inside == 0 && words.size() - i > rule.length() && isBegun(output, words, i)) {
                i = words.size();
            } else {
                found.add(new Found(i, rule));
                i += rule.length();
            }
        }
        return found;
    }

    private static boolean isAt(List<String> phrase, List<String> words, int position) {
        return position >= 0 && position + phrase.size() <= words.size()
                && words.subList(position, position + phrase.size()).equals(phrase);
    }

    /** Whether the text ends in the middle of the phrase, whose last word may be unfinished. */
    private static boolean isBegun(List<String> phrase, List<String> words, int position) {
        int last = words.size() - position - 1;
        return last > 0 && last < phrase.size()
                && words.subList(position, position + last).equals(phrase.subList(0, last))
                && (words.getLast().equals(phrase.get(last)) || words.getLast().length() >= MIN_UNFINISHED_LENGTH
                        && phrase.get(last).startsWith(words.getLast()));
    }

    /** Not the start of a word of its own: "viet" is not only "vietnam". */
    private void addUnfinished() {
        Set<String> unclear = new HashSet<>();
        shortForms.forEach((word, rule) -> {
            for (int length = MIN_UNFINISHED_LENGTH; length < word.length(); length++) {
                String start = word.substring(0, length);
                Rule other = unfinished.putIfAbsent(start, rule);
                if (other != null && !other.output.plain.equals(rule.output.plain)) {
                    unclear.add(start);
                }
            }
        });
        unfinished.keySet().removeIf(start -> unclear.contains(start) || TextNormalizer.isSyllable(start));
    }

    /** Those of the server, the built-in ones until others are chosen. */
    static Synonyms current() {
        Synonyms chosen = current;
        if (chosen == null) {
            chosen = builtIn();
            current = chosen;
        }
        return chosen;
    }

    /** Places that were read before have to be read again. */
    public static void use(Synonyms synonyms) {
        current = synonyms;
    }

    public static Synonyms builtIn() {
        try (InputStream in = Synonyms.class.getResourceAsStream(BUILT_IN)) {
            if (in == null) {
                throw new IllegalStateException("GeoSearch was built without config/synonyms.txt, so it has no built-in "
                        + "synonyms. Put this file back");
            }
            return read(in.readAllBytes());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** @throws IllegalArgumentException with the line that is wrong */
    public static Synonyms read(byte[] file) {
        String text;
        try {
            text = Encodings.of(file).newDecoder().decode(ByteBuffer.wrap(file)).toString();
        } catch (CharacterCodingException e) {
            throw new IllegalArgumentException("The file is not saved as UTF-8", e);
        }
        text = (text.startsWith(BYTE_ORDER_MARK) ? text.substring(1) : text).lines().map(String::strip)
                .collect(Collectors.joining("\n"));
        List<String> rows = text.lines().toList();
        for (int i = 0; i < rows.size(); i++) {
            String row = rows.get(i);
            int line = i + 1;
            MISTAKES.forEach((mistake, reason) -> {
                if (mistake.matcher(row).matches()) {
                    throw new IllegalArgumentException("Invalid synonym rule at line " + line + ": " + reason);
                }
            });
        }
        Lines lines = new Lines();
        try {
            lines.parse(new StringReader(text));
        } catch (ParseException e) {
            String reason = e.getCause() == null ? "" : ": " + e.getCause().getMessage();
            throw new IllegalArgumentException(e.getMessage() + reason, e);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return new Synonyms(lines);
    }

    /** "quận" for "q", null for a word that is no short form of a unit with a number. */
    Form numberedUnit(String word) {
        Rule rule = shortForms.get(word);
        return rule != null && rule.output.plain.size() == 1
                && TextNormalizer.NUMBERED_UNITS.containsKey(rule.output.plain.getFirst()) ? rule.output : null;
    }

    /** "quận 5" for "q5" and "q05", null for another word. */
    Form gluedUnit(String word) {
        int number = TextNormalizer.numberAt(word);
        Form unit = number == 0 || number == word.length() ? null : numberedUnit(word.substring(0, number));
        return unit == null ? null
                : Form.of(List.of(unit.accented.getFirst(), TextNormalizer.withoutLeadingZeros(word.substring(number))));
    }

    private boolean isUnit(String word) {
        return TextNormalizer.NUMBERED_UNITS.containsKey(word) || numberedUnit(word) != null;
    }

    /** Whether these words can also be meant as they are: "coffee" of Coffeeholic, "q" of Q Mart. */
    boolean haveOtherSpelling(Form text) {
        return IntStream.range(0, text.plain.size()).anyMatch(i -> canBeAName(text.plain, i))
                || !phrasesIn(inStepOne(text).plain, Set.of(), false).isEmpty();
    }

    private boolean canBeAName(List<String> words, int position) {
        Rule rule = shortForms.get(words.get(position));
        if (rule == null || !UNITS.contains(rule.output.plain)) {
            return rule != null && !CITIES.contains(rule.output.plain);
        }
        return position + 1 < words.size() && !TextNormalizer.isNumber(words.get(position + 1))
                && TextNormalizer.NUMBERED_UNITS.containsKey(rule.output.plain.getFirst());
    }

    /** Other words by which a text with these search words is found, without those it has. */
    List<AccentedWord> alternatives(List<String> words) {
        if (alternatives.values.isEmpty()) {
            return List.of();
        }
        Set<Form> found = new LinkedHashSet<>();
        for (int i = 0; i < words.size(); i++) {
            alternatives.at(words, i).forEach(found::addAll);
        }
        return found.stream().flatMap(form -> form.accented.stream()).map(AccentedWord::of).toList();
    }

    /** Collects the rules that the parser reads, instead of putting them into its own map. */
    private static final class Lines extends SolrSynonymParser {

        private final Map<List<String>, Form> forms = new HashMap<>();
        /** {@code a => b, c} */
        private final Map<List<String>, Set<List<String>>> mapped = new LinkedHashMap<>();
        /** {@code a, b, c} */
        private final Map<List<String>, Set<List<String>>> same = new LinkedHashMap<>();

        private Lines() {
            super(true, true, null);
        }

        @Override
        public CharsRef analyze(String text, CharsRefBuilder reuse) {
            List<String> words = TextNormalizer.accentedTokens(text);
            if (words.isEmpty()) {
                throw new IllegalArgumentException("'" + text + "' has no letter or digit");
            }
            return SynonymMap.Builder.join(words.toArray(String[]::new), reuse);
        }

        @Override
        public void add(CharsRef input, CharsRef output, boolean includeOrig) {
            (includeOrig ? same : mapped)
                    .computeIfAbsent(known(input), key -> new LinkedHashSet<>()).add(known(output));
        }

        /** With the accents of the first line that has any. */
        private List<String> known(CharsRef words) {
            Form form = Form.of(List.of(words.toString().split(String.valueOf(SynonymMap.WORD_SEPARATOR))));
            forms.merge(form.plain, form, (first, second) -> first.accented.equals(first.plain) ? second : first);
            return form.plain;
        }

        private Map<List<String>, Set<List<String>>> several() {
            Map<List<String>, Set<List<String>>> several = new LinkedHashMap<>(mapped);
            several.values().removeIf(outputs -> outputs.size() == 1);
            return several;
        }

        /** The one meaning of each form. Of forms that are the same it is that of a mapping, or else the longest. */
        private Map<List<String>, Form> meanings() {
            Map<List<String>, Form> meanings = new LinkedHashMap<>();
            mapped.forEach((input, outputs) -> {
                List<String> output = outputs.iterator().next();
                if (outputs.size() == 1 && (output.equals(input) || !leadsTo(input, output, meanings))) {
                    meanings.put(input, forms.get(output));
                }
            });
            Set<List<String>> seen = new HashSet<>();
            for (List<String> start : same.keySet()) {
                List<List<String>> group = new ArrayList<>(List.of(start));
                for (int i = 0; i < group.size(); i++) {
                    if (seen.add(group.get(i))) {
                        same.get(group.get(i)).stream().filter(form -> !group.contains(form)).forEach(group::add);
                    }
                }
                if (group.size() > 1) {
                    Form meaning = group.stream().map(meanings::get).filter(form -> form != null).findFirst()
                            .orElseGet(() -> longest(group));
                    group.stream().filter(form -> !form.equals(meaning.plain))
                            .forEach(form -> meanings.putIfAbsent(form, meaning));
                }
            }
            return meanings;
        }

        /** Of "a => b" and "b => a" only the first counts, and both are b. */
        private static boolean leadsTo(List<String> input, List<String> output, Map<List<String>, Form> meanings) {
            List<String> next = output;
            while (meanings.containsKey(next) && !meanings.get(next).plain.equals(next)) {
                next = meanings.get(next).plain;
                if (next.equals(input)) {
                    return true;
                }
            }
            return false;
        }

        /** A unit that is written out, or else the first form with the most words. */
        private Form longest(List<List<String>> group) {
            return forms.get(group.stream().max(Comparator.<List<String>, Boolean>comparing(UNITS::contains)
                    .thenComparing(List::size)).orElseThrow());
        }
    }
}
