package com.geosearch.search.engine;

import com.geosearch.search.model.NamePrefixes;
import com.geosearch.search.model.PlaceText;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntPredicate;
import org.apache.lucene.analysis.core.WhitespaceAnalyzer;
import org.apache.lucene.search.suggest.InputIterator;
import org.apache.lucene.search.suggest.Lookup;
import org.apache.lucene.search.suggest.analyzing.AnalyzingSuggester;
import org.apache.lucene.store.ByteArrayDataInput;
import org.apache.lucene.store.ByteBuffersDataOutput;
import org.apache.lucene.store.ByteBuffersDirectory;
import org.apache.lucene.util.BytesRef;

/**
 * Finds places by prefix. AnalyzingSuggester only matches from the start of a key, so a place gets one key per word of
 * its name, and one for its address: "cho phuong" and "phuong" for Chợ Phượng. The payload of a key lists the places
 * that have it. Words in the middle of the address and the other names of its area are left to {@link KeywordIndex}.
 *
 * <p>One suggester holds one segment of the places. A key is found by its weight in all segments together, as if there
 * was only one suggester, so that the number of segments does not change the results.
 */
final class PrefixSuggester {

    // Longer keys and more of them take much longer to build. What is left out can still be found through KeywordIndex.
    private static final int MAX_KEY_LENGTH = 40;
    private static final int MAX_PLACES_PER_KEY = 5000;
    private static final int MIN_KEYS_PER_SEGMENT = 16;
    /** Each candidate is scored, so a key that many places share must not bring thousands of them. */
    static final int MAX_PLACES = 1_000;

    private final AnalyzingSuggester suggester;

    PrefixSuggester(List<PlaceText> places, NamePrefixes prefixes) throws IOException {
        // AnalyzingSuggester sorts the keys itself.
        Map<String, Entry> entries = new HashMap<>();
        for (int id = 0; id < places.size(); id++) {
            PlaceText place = places.get(id);
            List<String> words = place.words().subList(0, place.displayLength());
            String text = String.join(" ", words);
            int offset = 0;
            int starts = prefixes.startsOf(place.name());
            // Where the name can start besides its first word, 0 when it has no common prefix.
            int firstStart = Integer.numberOfTrailingZeros(starts) % Integer.SIZE;
            // A key starts at each word of the name and at the start of the address. Words inside the prefix that many
            // names share would only add keys that tell the places apart no better than the first one.
            for (int position = 0; position <= Math.min(place.nameLength(), words.size() - 1); position++) {
                if (position == 0 || position >= firstStart) {
                    String key = text.substring(offset, Math.min(offset + MAX_KEY_LENGTH, text.length()));
                    entries.computeIfAbsent(key, k -> new Entry()).add(id, place.strengthAt(position, starts));
                }
                offset += words.get(position).length() + 1;
            }
        }
        // The keys and the queries are normalized words already, which only have to be split again.
        suggester = new AnalyzingSuggester(new ByteBuffersDirectory(), "suggest", new WhitespaceAnalyzer());
        suggester.build(new Entries(entries));
    }

    /** One key of one segment. */
    private record Found(Lookup.LookupResult key, int offset) {
    }

    /**
     * The places of the heaviest keys of all segments.
     *
     * @param offsets position of the first place of each segment
     * @param wanted false for the positions of places that are no longer there
     */
    static Set<Integer> lookup(List<PrefixSuggester> segments, int[] offsets, List<String> words, int maxKeys,
            IntPredicate wanted) {
        String text = String.join(" ", words);
        // Most segments only have a few of the heaviest keys. They are asked for a few first, and only those that could
        // have more keys that are heavier than the lightest one kept are asked again for all of them. Keys of equal
        // weight are kept in any order, as a single suggester would.
        int few = Math.min(maxKeys, Math.max(MIN_KEYS_PER_SEGMENT, 2 * maxKeys / Math.max(1, segments.size())));
        List<List<Lookup.LookupResult>> keys = segments.stream().map(segment -> segment.keys(text, few)).toList();
        long lightest = lightestKept(keys, maxKeys);
        List<Found> found = new ArrayList<>();
        for (int i = 0; i < segments.size(); i++) {
            List<Lookup.LookupResult> own = keys.get(i);
            if (own.size() == few && few < maxKeys && own.getLast().value > lightest) {
                own = segments.get(i).keys(text, maxKeys);
            }
            for (Lookup.LookupResult key : own) {
                found.add(new Found(key, offsets[i]));
            }
        }
        // Stable, so that equal keys keep the order of the segments.
        found.sort(Comparator.comparingLong((Found key) -> key.key().value).reversed());
        Set<Integer> places = new HashSet<>();
        for (Found key : found.subList(0, Math.min(maxKeys, found.size()))) {
            ByteArrayDataInput in = new ByteArrayDataInput(key.key().payload.bytes, key.key().payload.offset,
                    key.key().payload.length);
            while (!in.eof() && places.size() < MAX_PLACES) {
                int position = key.offset() + in.readVInt();
                if (wanted.test(position)) {
                    places.add(position);
                }
            }
        }
        return places;
    }

    private List<Lookup.LookupResult> keys(String text, int count) {
        return suggester.lookup(text, null, false, count);
    }

    /** The weight of the last key that is kept when all segments together have more than enough. */
    private static long lightestKept(List<List<Lookup.LookupResult>> keys, int maxKeys) {
        List<Long> weights = keys.stream().flatMap(List::stream).map(key -> key.value)
                .sorted(Comparator.reverseOrder()).toList();
        return weights.size() < maxKeys ? Long.MIN_VALUE : weights.get(maxKeys - 1);
    }

    private static BytesRef encode(Entry entry) throws IOException {
        ByteBuffersDataOutput out = new ByteBuffersDataOutput();
        for (int i = 0; i < entry.count; i++) {
            out.writeVInt(entry.places[i]);
        }
        return new BytesRef(out.toArrayCopy());
    }

    /** The places of a key while building. An array of numbers, because there are millions of keys. */
    private static final class Entry {

        private int[] places = new int[1];
        private int count;
        private double strength;

        private void add(int place, double keyStrength) {
            if (count < MAX_PLACES_PER_KEY) {
                if (count == places.length) {
                    places = Arrays.copyOf(places, 2 * count);
                }
                places[count++] = place;
            }
            strength = Math.max(strength, keyStrength);
        }
    }

    private static final class Entries implements InputIterator {

        private final Iterator<Map.Entry<String, Entry>> iterator;
        private long weight;
        private BytesRef payload;

        private Entries(Map<String, Entry> entries) {
            iterator = entries.entrySet().iterator();
        }

        @Override
        public BytesRef next() throws IOException {
            if (!iterator.hasNext()) {
                return null;
            }
            Map.Entry<String, Entry> next = iterator.next();
            weight = Math.round(next.getValue().strength * 100);
            payload = encode(next.getValue());
            return new BytesRef(next.getKey());
        }

        /** Heavier keys are returned first, so strong matches survive when there are more than {@code maxKeys}. */
        @Override
        public long weight() {
            return weight;
        }

        @Override
        public BytesRef payload() {
            return payload;
        }

        @Override
        public boolean hasPayloads() {
            return true;
        }

        @Override
        public Set<BytesRef> contexts() {
            return null;
        }

        @Override
        public boolean hasContexts() {
            return false;
        }
    }
}
