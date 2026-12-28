package com.geosearch.search.engine;

import com.geosearch.common.util.TextNormalizer;
import com.geosearch.common.util.TextNormalizer.AccentedWord;
import com.geosearch.place.model.GeoPoint;
import com.geosearch.place.model.Place;
import com.geosearch.search.model.JoinedWords;
import com.geosearch.search.model.NamePrefixes;
import com.geosearch.search.model.PlaceText;
import com.geosearch.search.model.Score;
import com.geosearch.search.model.SearchCriteria;
import com.geosearch.search.model.SearchQuery.Circle;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.apache.lucene.index.LeafReader;
import org.apache.lucene.util.Bits;
import org.apache.lucene.util.FixedBitSet;
import org.springframework.stereotype.Component;

/**
 * Searches the places of the dataset, all in RAM.
 *
 * <p>The places are split into segments with their own indexes. A large dataset is split into as many segments as the
 * processor has threads, at most, a few of which are built at the same time. A change only rebuilds the segment it adds
 * to, and a segment from which more than half of the places were removed. A search uses one {@link Snapshot} of all
 * segments, which is replaced as a whole, so it never sees a change half done and never waits for one.
 */
@Component
public class PlaceSearchEngine {

    private static final int MAX_CANDIDATES = 200;
    /** Places with fewer of the query words are not results. */
    private static final double MIN_TEXT_SIGNAL = 0.5;
    /**
     * Small enough to be rebuilt in about a second after a change. A search looks into every segment, so a larger
     * dataset is split into at most as many segments as there are threads.
     */
    static final int MIN_SEGMENT_SIZE = 8_192;
    // One build per this much heap, and at most one per core.
    private static final long HEAP_PER_BUILD = 384L << 20;
    private static final int CONCURRENT_BUILDS = Math.clamp(
            Runtime.getRuntime().maxMemory() / HEAP_PER_BUILD, 1, Runtime.getRuntime().availableProcessors());
    /** Bounds the RAM of the results that are kept for searches that repeat, in hits and words of the searches. */
    private static final int MAX_CACHED_WEIGHT = 100_000;
    private static final int MAX_ACCENTED_WORDS = 100_000;
    /** Rows with the same name and address within about 10 m are one entry of the list. */
    private static final double SAME_POINT = 1e4;

    private static final Comparator<Hit> ORDER = Comparator.comparing(Hit::score)
            .thenComparing(Hit::distanceKm, Comparator.nullsLast(Comparator.naturalOrder()));

    private final MemoryBudget memory;
    /**
     * The words with accents of the places that searches have compared by them, worked out once each. Places are
     * compared by identity and forgotten when they are gone.
     */
    private final Cache<Place, List<AccentedWord>> accented = Caffeine.newBuilder().weakKeys().build();
    /** Places share most words, so each word with accents is kept once. */
    private final Cache<AccentedWord, AccentedWord> accentedWords =
            Caffeine.newBuilder().maximumSize(MAX_ACCENTED_WORDS).build();
    /** Changes are made one after the other. Searches do not take it. */
    private final Object changing = new Object();
    private volatile Snapshot current = Snapshot.of(List.of(), NamePrefixes.NONE, 0, null);
    private volatile boolean expectsPlaces;

    private record Request(SearchCriteria criteria, Circle circle) {
    }

    /**
     * @param text the words of the place
     * @param distanceKm from the focus, null without one
     */
    public record Hit(Place place, PlaceText text, Score score, Double distanceKm) {
    }

    /** @param wordWeights to score places of other sources in the same way */
    public record Matches(double[] wordWeights, List<Hit> hits) {
    }

    /**
     * What a change did, counted in rows. Rows that share an id are one place with several names.
     *
     * @param places rows after the change
     * @param added rows with an id that was not there before
     * @param replaced rows that took the place of old rows with the same id. Unchanged places are not counted, so
     *         loading the same data again changes nothing
     * @param removed rows that are gone without a new row of the same id
     */
    public record Change(int places, int added, int replaced, int removed) {
    }

    /** @param updatedAt when the places last changed, null before the first change */
    public record Status(int places, Instant updatedAt) {
    }

    public PlaceSearchEngine() {
        this(Runtime.getRuntime().maxMemory());
    }

    /** @param heap in bytes, which bounds how many places are taken */
    PlaceSearchEngine(long heap) {
        memory = new MemoryBudget(heap);
    }

    /** Adds places, and replaces the places that have the same id with them. */
    public Change upsert(List<Place> places) {
        synchronized (changing) {
            List<Place> changed = changed(Place.byId(places));
            if (changed.isEmpty()) {
                return new Change(current.size(), 0, 0, 0);
            }
            memory.require(all(), changed);
            Set<String> ids = new HashSet<>();
            changed.forEach(place -> ids.add(place.id()));
            return apply(ids, changed);
        }
    }

    /** Removes the places with these ids. Ids that are not there are ignored. */
    public Change remove(Collection<String> ids) {
        synchronized (changing) {
            if (ids.stream().noneMatch(current.positions::containsKey)) {
                return new Change(current.size(), 0, 0, 0);
            }
            return apply(new HashSet<>(ids), List.of());
        }
    }

    /**
     * Replaces all places with these, with as little work as possible: only the ids whose rows differ are indexed again,
     * unless that is most of them. So a large file with a few changes is loaded quickly and with little memory.
     */
    public Change replace(List<Place> places) {
        return replace(places, Instant.now());
    }

    /** @param at when these places last changed, for those that were saved before a restart */
    public Change replace(List<Place> places, Instant at) {
        synchronized (changing) {
            Snapshot snapshot = current;
            Difference difference = difference(places);
            List<Place> changed = difference.changed();
            if (changed.isEmpty() && difference.gone().isEmpty()) {
                return new Change(snapshot.size(), 0, 0, 0);
            }
            memory.require(all(), difference.rebuild() ? places : changed);
            if (difference.rebuild()) {
                int replaced = snapshot.rowsReplacedBy(changed);
                List<PlaceText> texts = texts(places);
                NamePrefixes prefixes = NamePrefixes.of(texts.stream().map(PlaceText::name).toList());
                current = Snapshot.of(build(places, texts, segmentSize(places.size()), prefixes), prefixes,
                        places.size(), at);
                return new Change(current.size(), changed.size() - replaced, replaced,
                        snapshot.rowsOf(difference.gone()));
            }
            Set<String> ids = new HashSet<>(difference.gone());
            changed.forEach(place -> ids.add(place.id()));
            return apply(ids, changed);
        }
    }

    /**
     * How all places differ from the ones that are there.
     *
     * @param changed the rows of the ids that are new or whose rows differ
     * @param gone the ids that are not among them any more
     * @param rebuild whether so much differs that everything is indexed again
     */
    private record Difference(List<Place> changed, Set<String> gone, boolean rebuild) {
    }

    private Difference difference(List<Place> places) {
        Snapshot snapshot = current;
        Map<String, List<Place>> wanted = Place.byId(places);
        List<Place> changed = changed(wanted);
        Set<String> gone = new HashSet<>(snapshot.positions.keySet());
        gone.removeAll(wanted.keySet());
        return new Difference(changed, gone, changed.size() + snapshot.rowsOf(gone) > snapshot.size() / 2);
    }

    /**
     * Whether these places can be added to the ones that are there, so that nothing else is changed first when they
     * cannot.
     *
     * @throws com.geosearch.common.exception.ApiException when they do not fit in memory
     */
    public void requireRoom(List<Place> places) {
        memory.require(all(), places);
    }

    /**
     * Whether all places can be replaced with these, as {@link #replace} does it.
     *
     * @throws com.geosearch.common.exception.ApiException when they do not fit in memory
     */
    public void requireRoomToReplace(List<Place> places) {
        Difference difference = difference(places);
        memory.require(all(), difference.rebuild() ? places : difference.changed());
    }

    /**
     * These places, where an equal one is searched already that one. Whoever keeps places as well, such as the store,
     * then keeps the same objects, and loading the same data again does not take its memory twice.
     */
    public List<Place> known(List<Place> places) {
        Snapshot snapshot = current;
        return places.stream()
                .map(place -> snapshot.rows(place.id()).stream().filter(place::equals).findFirst().orElse(place))
                .toList();
    }

    int segments() {
        return current.segments().size();
    }

    private List<Place> changed(Map<String, List<Place>> wanted) {
        Snapshot snapshot = current;
        return wanted.entrySet().stream()
                .filter(entry -> !entry.getValue().equals(snapshot.rows(entry.getKey())))
                .flatMap(entry -> entry.getValue().stream())
                .toList();
    }

    /** Removes the rows of these ids, then adds places, which can have some of those ids. Called while changing. */
    private Change apply(Set<String> ids, List<Place> added) {
        Snapshot snapshot = current;
        List<Segment> segments = compacted(snapshot.without(ids), snapshot.prefixes);
        int replaced = snapshot.rowsReplacedBy(added);
        Set<String> gone = new HashSet<>(ids);
        added.forEach(place -> gone.remove(place.id()));
        int removed = snapshot.rowsOf(gone);
        if (!added.isEmpty()) {
            // Small segments of earlier changes are rebuilt with the new places, so that their number stays low.
            List<Place> pending = new ArrayList<>(added);
            List<PlaceText> texts = new ArrayList<>(texts(added));
            while (!segments.isEmpty() && segments.getLast().size() + pending.size() <= MIN_SEGMENT_SIZE) {
                Segment last = segments.removeLast();
                pending.addAll(0, last.live(last.places()));
                texts.addAll(0, last.live(last.texts()));
            }
            int size = segmentSize(Snapshot.size(segments) + pending.size());
            segments.addAll(build(pending, texts, size, snapshot.prefixes));
        }
        current = Snapshot.of(segments, snapshot.prefixes, snapshot.prefixesFor, Instant.now());
        return new Change(current.size(), added.size() - replaced, replaced, removed);
    }

    /** All rows, in the order they were added. */
    public List<Place> all() {
        Snapshot snapshot = current;
        return IntStream.range(0, snapshot.places.size())
                .filter(position -> !snapshot.removed.get(position))
                .mapToObj(snapshot.places::get)
                .toList();
    }

    /** The rows with this id, in the order they were added. Empty when there are none. */
    public List<Place> find(String id) {
        return current.rows(id);
    }

    public Status status() {
        Snapshot snapshot = current;
        return new Status(snapshot.size(), snapshot.updatedAt);
    }

    public int size() {
        return current.size();
    }

    /** @param expectsPlaces whether there should be places that could not be loaded so far */
    public void expectPlaces(boolean expectsPlaces) {
        this.expectsPlaces = expectsPlaces;
    }

    /** Whether nothing can be found because the places are not loaded, and not because there are none. */
    public boolean lacksPlaces() {
        return expectsPlaces && size() == 0;
    }

    /** The common starts of the names, to score places of other sources in the same way. */
    public NamePrefixes namePrefixes() {
        return current.prefixes;
    }

    /** How rare each query word is among the places, without looking for places. */
    public double[] wordWeights(SearchCriteria criteria) {
        Snapshot snapshot = current;
        return snapshot.size() == 0 || criteria.words().isEmpty()
                ? criteria.equalWordWeights()
                : snapshot.keywords.wordWeights(criteria);
    }

    /**
     * Every match, best first. The caller cuts the list, because only it knows what the other sources found.
     *
     * @param circle null to search everywhere
     */
    public Matches search(SearchCriteria criteria, Circle circle) {
        Snapshot snapshot = current;
        if (snapshot.size() == 0 || criteria.words().isEmpty()) {
            return new Matches(criteria.equalWordWeights(), List.of());
        }
        // While typing, the same search comes again and again. The cache belongs to these places, so never outlives them.
        Request request = new Request(criteria, circle);
        Matches matches = snapshot.results.getIfPresent(request);
        if (matches == null) {
            matches = match(snapshot, criteria, circle);
            snapshot.results.put(request, matches);
        }
        return matches;
    }

    private Matches match(Snapshot snapshot, SearchCriteria criteria, Circle circle) {
        // The nearest matches of where the results have to be are candidates too.
        GeoPoint around = circle == null ? criteria.focus() : circle.center();
        KeywordIndex.Found found = snapshot.keywords.search(criteria, circle, around, MAX_CANDIDATES);
        BitSet candidates = new BitSet(snapshot.places.size());
        // "vn" also starts VNPT, which would not be among so many places with "Việt Nam" in their address.
        Stream.concat(Stream.of(criteria.words()), found.joined().stream().map(JoinedWords::query))
                .forEach(words -> PrefixSuggester.lookup(snapshot.suggesters, snapshot.offsets, words, MAX_CANDIDATES,
                        position -> !snapshot.removed.get(position)).forEach(candidates::set));
        found.places().forEach(candidates::set);
        criteria.withoutKinds().forEach(named -> snapshot.keywords.search(named, circle, around, MAX_CANDIDATES)
                .places().forEach(candidates::set));

        SearchCriteria known = criteria.withJoined(found.joined());
        // The positions are in the order of the file, so equal places keep that order while the user goes on typing.
        int[] positions = candidates.stream().toArray();
        List<Hit> sorted = Arrays.stream(positions)
                .filter(position -> isWanted(snapshot.places.get(position), criteria, circle))
                .mapToObj(position -> hit(snapshot, position, known, found.wordWeights()))
                .filter(hit -> isRelevant(hit.score()))
                .sorted(ORDER)
                .toList();
        return new Matches(found.wordWeights(), preferAccents(withoutNoise(withoutRepeats(sorted)), criteria));
    }

    /** Enough of the query is in the place, or its whole name is at least that much of the query. */
    private static boolean isRelevant(Score score) {
        return score.signals().text() >= MIN_TEXT_SIGNAL || score.signals().phrase() >= MIN_TEXT_SIGNAL;
    }

    /** What a user sees of a hit in a list: two hits that look the same are one entry. */
    private record Look(String name, PlaceText text, long lat, long lng) {

        @Override
        public int hashCode() {
            return 31 * (31 * text.displayHash() + Long.hashCode(lat)) + Long.hashCode(lng);
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Look look && lat == look.lat && lng == look.lng && text.looksLike(look.text)
                    && TextNormalizer.accentedWords(name).equals(TextNormalizer.accentedWords(look.name));
        }
    }

    /** Rows of one place, and rows that look the same to a user, appear once: the best of them. */
    private static List<Hit> withoutRepeats(List<Hit> hits) {
        Set<String> ids = new HashSet<>();
        Set<Look> looks = new HashSet<>();
        return hits.stream()
                .filter(hit -> ids.add(hit.place().id()) && looks.add(new Look(hit.place().name(), hit.text(),
                        Math.round(hit.place().point().lat() * SAME_POINT),
                        Math.round(hit.place().point().lng() * SAME_POINT))))
                .toList();
    }

    /** Places that miss words are only worth showing when there is nothing better. */
    private static List<Hit> withoutNoise(List<Hit> hits) {
        List<Hit> complete = hits.stream().filter(hit -> hit.score().match() != Score.MatchType.PARTIAL).toList();
        return complete.isEmpty() ? hits : complete;
    }

    /**
     * Accents do not decide what is found, but when some of the best places have the words with the typed accents,
     * those that only have them without come after them. When no place has them, the accents were probably wrong.
     */
    private List<Hit> preferAccents(List<Hit> hits, SearchCriteria criteria) {
        if (criteria.accented().isEmpty()) {
            return hits;
        }
        List<Accents> checked = hits.stream().map(hit -> withoutStreet(hit, criteria))
                .map(hit -> accents(hit, criteria.accented())).toList();
        int most = checked.stream().mapToInt(Accents::found).max().orElse(0);
        return checked.stream()
                // Decides between equal scores: "chợ phương" can be a half typed "Chợ Phượng", but is "Chợ Phương".
                .sorted(Comparator.comparingInt(Accents::same).reversed())
                .map(accents -> accents.found() < most ? withOtherAccents(accents.hit(), criteria) : accents.hit())
                .sorted(ORDER)
                .toList();
    }

    private static Hit withOtherAccents(Hit hit, SearchCriteria criteria) {
        return new Hit(hit.place(), hit.text(), criteria.withOtherAccents(hit.score(), hit.distanceKm()),
                hit.distanceKm());
    }

    /**
     * How many of the accented query words the name or the address of a hit has with those accents.
     *
     * @param found also when a tone was not typed
     * @param same with the same tone
     */
    private record Accents(Hit hit, int found, int same) {
    }

    /** "Đường" was looked for as "duong", which is also the "Dương" of a name. */
    private Hit withoutStreet(Hit hit, SearchCriteria criteria) {
        if (!criteria.namesStreet() || hit.score().match() != Score.MatchType.NAME) {
            return hit;
        }
        List<AccentedWord> words = accented.get(hit.place(), this::accentedWords);
        boolean isOnlyInName = !words.contains(SearchCriteria.STREET)
                && words.stream().anyMatch(word -> word.plain().equals(SearchCriteria.STREET.plain()));
        return !isOnlyInName ? hit
                : new Hit(hit.place(), hit.text(), criteria.withoutStreet(hit.score(), hit.distanceKm()), hit.distanceKm());
    }

    private Accents accents(Hit hit, List<AccentedWord> query) {
        List<AccentedWord> words = accented.get(hit.place(), this::accentedWords);
        int found = 0;
        int same = 0;
        for (int i = 0; i < query.size(); i++) {
            AccentedWord typed = query.get(i);
            boolean unfinished = i == query.size() - 1;
            if (typed.hasAccents() && words.stream().anyMatch(word -> typed.matches(word, unfinished))) {
                found++;
                if (words.stream().anyMatch(word -> typed.tones().equals(word.tones())
                        && typed.matches(word, unfinished))) {
                    same++;
                }
            }
        }
        return new Accents(hit, found, same);
    }

    private List<AccentedWord> accentedWords(Place place) {
        return Stream.of(place.name(), place.address().text(), place.address().areas().names())
                .map(TextNormalizer::accentedSearchWords)
                .flatMap(words -> Stream.concat(words.stream(),
                        TextNormalizer.alternatives(words.stream().map(AccentedWord::plain).toList()).stream()))
                .map(word -> accentedWords.get(word, Function.identity()))
                .toList();
    }

    private static boolean isWanted(Place place, SearchCriteria criteria, Circle circle) {
        return (circle == null || circle.contains(place.point())) && !criteria.excludes(place.address().areas());
    }

    private static Hit hit(Snapshot snapshot, int position, SearchCriteria criteria, double[] wordWeights) {
        Place place = snapshot.places.get(position);
        Double distanceKm = criteria.focus() == null ? null : criteria.focus().distanceKmTo(place.point());
        PlaceText text = snapshot.texts.get(position);
        Score score = criteria.score(text, snapshot.starts[position], wordWeights, distanceKm,
                place.address().areas());
        return new Hit(place, text, score, distanceKm);
    }

    private static List<PlaceText> texts(List<Place> places) {
        return places.parallelStream()
                .map(place -> PlaceText.of(place.name(), place.address().text(), place.address().areas().names()))
                .toList();
    }

    /**
     * A segment that lost more than half of its places is rebuilt without them, so that removed places do not use RAM
     * or slow down searches for long. Neighbours that became small are joined, because every search looks into each
     * segment, and with updates day after day there would be more and more of them.
     */
    private static List<Segment> compacted(List<Segment> segments, NamePrefixes prefixes) {
        List<List<Segment>> groups = new ArrayList<>();
        for (Segment segment : segments) {
            if (groups.isEmpty() || Snapshot.size(groups.getLast()) + segment.size() > MIN_SEGMENT_SIZE) {
                groups.add(new ArrayList<>());
            }
            groups.getLast().add(segment);
        }
        return inBatches(groups, group -> {
            Segment first = group.getFirst();
            return group.size() == 1 && first.removed().cardinality() <= first.places().size() / 2
                    ? first
                    : Segment.build(group.stream().flatMap(segment -> segment.live(segment.places()).stream()).toList(),
                            group.stream().flatMap(segment -> segment.live(segment.texts()).stream()).toList(),
                            prefixes);
        });
    }

    private static int segmentSize(int places) {
        int threads = Runtime.getRuntime().availableProcessors();
        return Math.max(MIN_SEGMENT_SIZE, (places + threads - 1) / threads);
    }

    private static List<Segment> build(List<Place> places, List<PlaceText> texts, int size, NamePrefixes prefixes) {
        List<Integer> starts = IntStream.iterate(0, start -> start < places.size(), start -> start + size)
                .boxed()
                .toList();
        return inBatches(starts, start -> {
            int end = Math.min(start + size, places.size());
            return Segment.build(places.subList(start, end), texts.subList(start, end), prefixes);
        });
    }

    /**
     * Applies a step that builds segments to all items, a few at the same time: building needs much memory of its own,
     * and all at once would need more than a small server has.
     */
    private static <T> List<Segment> inBatches(List<T> items, Function<T, Segment> step) {
        List<Segment> segments = new ArrayList<>(items.size());
        for (int start = 0; start < items.size(); start += CONCURRENT_BUILDS) {
            segments.addAll(items.subList(start, Math.min(start + CONCURRENT_BUILDS, items.size())).parallelStream()
                    .map(step)
                    .toList());
        }
        return segments;
    }

    /**
     * Places that were indexed together. Immutable: removing places makes a copy that marks them.
     *
     * @param removed positions of the places that are no longer there
     */
    private record Segment(List<Place> places, List<PlaceText> texts, PrefixSuggester suggester,
            LeafReader keywords, BitSet removed) {

        static Segment build(List<Place> places, List<PlaceText> texts, NamePrefixes prefixes) {
            try {
                return new Segment(List.copyOf(places), List.copyOf(texts), new PrefixSuggester(texts, prefixes),
                        KeywordIndex.build(places, texts), new BitSet());
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        int size() {
            return places.size() - removed.cardinality();
        }

        /** The elements of places that are still there, of a list in the order of the places. */
        <T> List<T> live(List<T> all) {
            return IntStream.range(0, all.size()).filter(i -> !removed.get(i)).mapToObj(all::get).toList();
        }

        Segment without(BitSet more) {
            BitSet all = (BitSet) removed.clone();
            all.or(more);
            return new Segment(places, texts, suggester, keywords, all);
        }

        /** Null when all places are there. */
        Bits liveBits() {
            if (removed.isEmpty()) {
                return null;
            }
            FixedBitSet live = new FixedBitSet(places.size());
            live.set(0, places.size());
            removed.stream().forEach(live::clear);
            return live;
        }
    }

    /**
     * All segments, with the places of all of them in one list. A position counts across the segments, in the order the
     * places were added.
     *
     * @param size how many places are there
     * @param positions of the places that are there, by id
     * @param prefixesFor how many places there were when the common starts of the names were last looked for
     * @param starts for every position where its name can start, see {@link NamePrefixes#startsOf}
     * @param updatedAt null before the first change
     */
    private record Snapshot(List<Segment> segments, List<Place> places, List<PlaceText> texts, int[] offsets,
            BitSet removed, int size, Map<String, List<Integer>> positions, List<PrefixSuggester> suggesters,
            KeywordIndex keywords, NamePrefixes prefixes, int prefixesFor, int[] starts, Instant updatedAt,
            Cache<Request, Matches> results) {

        static Snapshot of(List<Segment> segments, NamePrefixes prefixes, int prefixesFor, Instant updatedAt) {
            List<Place> places = new ArrayList<>();
            List<PlaceText> texts = new ArrayList<>();
            int[] offsets = new int[segments.size()];
            BitSet removed = new BitSet();
            Map<String, List<Integer>> positions = new HashMap<>();
            for (int i = 0; i < segments.size(); i++) {
                Segment segment = segments.get(i);
                offsets[i] = places.size();
                for (int local = 0; local < segment.places().size(); local++) {
                    int position = offsets[i] + local;
                    if (segment.removed().get(local)) {
                        removed.set(position);
                    } else {
                        positions.computeIfAbsent(segment.places().get(local).id(), id -> new ArrayList<>(1))
                                .add(position);
                    }
                }
                places.addAll(segment.places());
                texts.addAll(segment.texts());
            }
            int size = size(segments);
            // Changes of single places rarely change the common starts, so they are only looked for again after larger
            // changes.
            if (Math.abs(size - prefixesFor) >= Math.max(20, prefixesFor / 4)) {
                prefixes = NamePrefixes.of(IntStream.range(0, places.size())
                        .filter(position -> !removed.get(position))
                        .mapToObj(position -> texts.get(position).name())
                        .toList());
                prefixesFor = size;
            }
            return new Snapshot(List.copyOf(segments), places, texts, offsets, removed, size, positions,
                    segments.stream().map(Segment::suggester).toList(),
                    new KeywordIndex(segments.stream().map(Segment::keywords).toList(),
                            segments.stream().map(Segment::liveBits).toList()),
                    prefixes, prefixesFor, starts(texts, prefixes), updatedAt,
                    Caffeine.newBuilder().maximumWeight(MAX_CACHED_WEIGHT)
                            // A word, with and without accents, takes about as much as two hits.
                            .<Request, Matches>weigher((request, matches) ->
                                    matches.hits().size() + 2 * request.criteria().words().size() + 1)
                            .build());
        }

        // Worked out once, not for every candidate of every search.
        private static int[] starts(List<PlaceText> texts, NamePrefixes prefixes) {
            return texts.parallelStream().mapToInt(text -> prefixes.startsOf(text.name())).toArray();
        }

        List<Place> rows(String id) {
            return positions.getOrDefault(id, List.of()).stream().map(places::get).toList();
        }

        int rowsOf(Collection<String> ids) {
            return ids.stream().mapToInt(id -> positions.getOrDefault(id, List.of()).size()).sum();
        }

        int rowsReplacedBy(List<Place> added) {
            return (int) added.stream().filter(place -> positions.containsKey(place.id())).count();
        }

        static int size(List<Segment> segments) {
            return segments.stream().mapToInt(Segment::size).sum();
        }

        /** The segments with the places of these ids marked as removed. Segments without any place left are dropped. */
        List<Segment> without(Set<String> ids) {
            Map<Integer, BitSet> bySegment = new HashMap<>();
            for (String id : ids) {
                for (int position : positions.getOrDefault(id, List.of())) {
                    int segment = segmentOf(position);
                    bySegment.computeIfAbsent(segment, s -> new BitSet()).set(position - offsets[segment]);
                }
            }
            List<Segment> result = new ArrayList<>();
            for (int i = 0; i < segments.size(); i++) {
                Segment segment = bySegment.containsKey(i)
                        ? segments.get(i).without(bySegment.get(i))
                        : segments.get(i);
                if (segment.size() > 0) {
                    result.add(segment);
                }
            }
            return result;
        }

        private int segmentOf(int position) {
            int found = Arrays.binarySearch(offsets, position);
            return found >= 0 ? found : -found - 2;
        }
    }
}
