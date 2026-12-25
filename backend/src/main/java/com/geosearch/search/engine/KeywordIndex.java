package com.geosearch.search.engine;

import com.geosearch.common.util.TextNormalizer;
import com.geosearch.common.util.TextNormalizer.NumberedUnit;
import com.geosearch.geography.model.AdminAreas;
import com.geosearch.place.model.GeoPoint;
import com.geosearch.place.model.Place;
import com.geosearch.search.model.JoinedWords;
import com.geosearch.search.model.PlaceText;
import com.geosearch.search.model.SearchCriteria;
import com.geosearch.search.model.SearchQuery.Circle;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.apache.lucene.document.Document;
import org.apache.lucene.document.Field;
import org.apache.lucene.document.IntPoint;
import org.apache.lucene.document.LatLonDocValuesField;
import org.apache.lucene.document.LatLonPoint;
import org.apache.lucene.document.StringField;
import org.apache.lucene.document.TextField;
import org.apache.lucene.index.DirectoryReader;
import org.apache.lucene.index.FilterLeafReader;
import org.apache.lucene.index.IndexReader;
import org.apache.lucene.index.IndexWriter;
import org.apache.lucene.index.IndexWriterConfig;
import org.apache.lucene.index.LeafReader;
import org.apache.lucene.index.LeafReaderContext;
import org.apache.lucene.index.LogDocMergePolicy;
import org.apache.lucene.index.MultiReader;
import org.apache.lucene.index.PostingsEnum;
import org.apache.lucene.index.SerialMergeScheduler;
import org.apache.lucene.index.Term;
import org.apache.lucene.index.Terms;
import org.apache.lucene.index.TermsEnum;
import org.apache.lucene.search.BooleanClause;
import org.apache.lucene.search.BooleanQuery;
import org.apache.lucene.search.BoostQuery;
import org.apache.lucene.search.ConstantScoreQuery;
import org.apache.lucene.search.DisjunctionMaxQuery;
import org.apache.lucene.search.DocIdSetIterator;
import org.apache.lucene.search.FuzzyQuery;
import org.apache.lucene.search.IndexSearcher;
import org.apache.lucene.search.MultiCollectorManager;
import org.apache.lucene.search.MultiTermQuery;
import org.apache.lucene.search.PrefixQuery;
import org.apache.lucene.search.Query;
import org.apache.lucene.search.ScoreDoc;
import org.apache.lucene.search.Sort;
import org.apache.lucene.search.TermInSetQuery;
import org.apache.lucene.search.TermQuery;
import org.apache.lucene.search.TopDocs;
import org.apache.lucene.search.TopFieldCollectorManager;
import org.apache.lucene.search.TopScoreDocCollectorManager;
import org.apache.lucene.store.ByteBuffersDataOutput;
import org.apache.lucene.store.ByteBuffersDirectory;
import org.apache.lucene.store.SingleInstanceLockFactory;
import org.apache.lucene.util.Bits;
import org.apache.lucene.util.BytesRef;
import org.apache.lucene.util.StringHelper;

/**
 * Finds places by keyword: words in any order, an unfinished last word, one typo per word, words typed without a space.
 * Places with all the words are looked for first. BM25 only picks the candidates, their order comes from
 * {@link com.geosearch.search.model.Score}.
 *
 * <p>Each segment of the places has its own Lucene index, built by {@link #build}. They are searched together, so that
 * BM25 counts the words of all places, and a document number is the position of its place among all segments. Places
 * that were removed are skipped, but still count for BM25 until their segment is rebuilt, as in Lucene itself.
 */
final class KeywordIndex {

    private static final String TEXT = "text";
    /** Neighbouring words written as one, for queries without spaces. */
    private static final String JOINED = "joined";
    private static final String POINT = "point";
    /** The first one or two letters of each word. */
    private static final String START = "start";
    private static final int START_LENGTH = 2;
    /** The ids of the administrative units. The type of the unit is added to the field name. */
    private static final String UNIT = "unit";
    private static final String OLD_UNIT = "oldUnit";
    private static final int MAX_PREFIX_EXPANSIONS = 64;
    private static final int MAX_FUZZY_EXPANSIONS = 10;
    /** Above any BM25 score, so that places known to be in the wanted area come first among the candidates. */
    private static final float AREA_BOOST = 1_000;
    /** Just enough to be found. */
    private static final float SHORT_FORM_SCORE = 0.001f;

    private static final int MAX_CACHED_WORDS = 10_000;

    private final IndexSearcher searcher;
    private final IndexReader reader;
    /** The words of queries repeat a lot while typing, and counting their places is not free. */
    private final Cache<Word, WeighedWord> words = Caffeine.newBuilder().maximumSize(MAX_CACHED_WORDS).build();

    /** Whether places have the words that a query can be with fewer spaces. Most of them do not exist. */
    private final Cache<Word, Boolean> joinedWords = Caffeine.newBuilder().maximumSize(MAX_CACHED_WORDS).build();

    /**
     * @param joined what the word can be together with its neighbours
     * @param shortForm whether it is a short form that can also be the start of another word, "hcm" of HCMUTE
     */
    private record Word(String text, boolean unfinished, List<Word> joined, boolean shortForm) {
    }

    /** @param corrected whether no place has the word as typed, so it stands for a typo or for joined words */
    private record WeighedWord(Query query, double weight, boolean corrected) {
    }

    /**
     * @param places positions of places that have at least one word of the query
     * @param wordWeights how much each query word says about what the user wants: rare words say more
     * @param joined the neighbouring query words that some place has as one
     */
    record Found(Set<Integer> places, double[] wordWeights, List<JoinedWords> joined) {
    }

    private record Weighed(Query anyWord, Query everyWord, double[] wordWeights, boolean corrected) {
    }

    /**
     * @param segments as {@link #build} made them, in the order of the places
     * @param live for each segment the places that are still there, null when all are
     */
    KeywordIndex(List<LeafReader> segments, List<Bits> live) {
        LeafReader[] readers = new LeafReader[segments.size()];
        for (int i = 0; i < readers.length; i++) {
            readers[i] = live.get(i) == null ? segments.get(i) : new WithoutRemoved(segments.get(i), live.get(i));
        }
        try {
            reader = new MultiReader(readers, false);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        // One thread per search: handing segments to other threads costs more than it saves, and under load the
        // other cores already run other searches.
        searcher = new IndexSearcher(reader);
    }

    /** The index of one segment. A document number is the position of its place in the segment. */
    static LeafReader build(List<Place> places, List<PlaceText> texts) throws IOException {
        // Files as byte arrays: with the default buffers, every search would copy several objects per file.
        ByteBuffersDirectory directory = new ByteBuffersDirectory(
                new SingleInstanceLockFactory(), ByteBuffersDataOutput::new, ByteBuffersDirectory.OUTPUT_AS_BYTE_ARRAY);
        // One segment in insertion order. Segments are built at the same time, each on one thread.
        IndexWriterConfig config = new IndexWriterConfig(TextNormalizer.ANALYZER)
                .setMergePolicy(new LogDocMergePolicy())
                .setMergeScheduler(new SerialMergeScheduler())
                .setUseCompoundFile(false)
                .setRAMBufferSizeMB(64);
        try (IndexWriter writer = new IndexWriter(directory, config)) {
            for (int i = 0; i < places.size(); i++) {
                GeoPoint point = places.get(i).point();
                AdminAreas areas = places.get(i).address().areas();
                Document document = new Document();
                document.add(new TextField(TEXT, String.join(" ", texts.get(i).words()), Field.Store.NO));
                addJoinedWords(document, texts.get(i).words());
                document.add(new TextField(START, starts(texts.get(i).words()), Field.Store.NO));
                // The point index leaves places far away out, the doc values give the distance of the others.
                document.add(new LatLonPoint(POINT, point.lat(), point.lng()));
                document.add(new LatLonDocValuesField(POINT, point.lat(), point.lng()));
                areas.current().forEach(unit -> document.add(new IntPoint(UNIT + unit.type(), unit.id())));
                areas.old().forEach(unit -> document.add(new IntPoint(OLD_UNIT + unit.type(), unit.id())));
                writer.addDocument(document);
            }
            writer.forceMerge(1);
        }
        return DirectoryReader.open(directory).leaves().getFirst().reader();
    }

    /** A segment without the places that were removed from it. */
    private static final class WithoutRemoved extends FilterLeafReader {

        private final Bits live;
        private final int numDocs;

        private WithoutRemoved(LeafReader in, Bits live) {
            super(in);
            this.live = live;
            int count = 0;
            for (int doc = 0; doc < live.length(); doc++) {
                count += live.get(doc) ? 1 : 0;
            }
            this.numDocs = count;
        }

        @Override
        public Bits getLiveDocs() {
            return live;
        }

        @Override
        public int numDocs() {
            return numDocs;
        }

        // The terms are those of the segment, only the documents that are still there differ.
        @Override
        public CacheHelper getCoreCacheHelper() {
            return in.getCoreCacheHelper();
        }

        @Override
        public CacheHelper getReaderCacheHelper() {
            return null;
        }
    }

    private static String starts(List<String> words) {
        StringBuilder starts = new StringBuilder();
        for (String word : words) {
            for (int length = 1; length <= Math.min(START_LENGTH, word.length()); length++) {
                starts.append(word, 0, length).append(' ');
            }
        }
        return starts.toString();
    }

    private static void addJoinedWords(Document document, List<String> words) {
        for (int start = 0; start < words.size(); start++) {
            StringBuilder joined = new StringBuilder(words.get(start));
            int end = Math.min(start + PlaceText.MAX_JOINED_WORDS, words.size());
            for (String next : words.subList(start + 1, end)) {
                document.add(new StringField(JOINED, joined.append(next).toString(), Field.Store.NO));
            }
        }
    }

    double[] wordWeights(SearchCriteria criteria) {
        try {
            return weigh(criteria.words(), known(criteria.joined())).wordWeights();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * The places that match best and, with an origin, the nearest ones. Places with all words come first: those with
     * only some of them are only shown when none has all, so they are only looked for when too few have all of them or
     * a word had to be corrected.
     *
     * @param origin where the nearest places are looked for, null when unknown
     * @param circle null to search everywhere
     */
    Found search(SearchCriteria criteria, Circle circle, GeoPoint origin, int limit) {
        try {
            List<JoinedWords> joined = known(criteria.joined());
            Weighed weighed = weigh(criteria.words(), joined);
            Set<Integer> places = new HashSet<>();
            Query everyWord = withUnits(weighed.everyWord(), criteria.units());
            addBest(filtered(everyWord, criteria.wanted(), circle), origin, limit, places);
            if (places.size() < limit || weighed.corrected()) {
                // A typing error can be another word: "anh dong" for "anh duong".
                Query anyWord = places.isEmpty() ? withTypos(criteria.words(), joined) : weighed.anyWord();
                addBest(filtered(anyWord, criteria.wanted(), circle), origin, limit, places);
            }
            return new Found(places, weighed.wordWeights(), joined);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Any of the words, each as it was typed or with one typo. */
    private Query withTypos(List<String> words, List<JoinedWords> joined) throws IOException {
        BooleanQuery.Builder query = new BooleanQuery.Builder();
        for (int i = 0; i < words.size(); i++) {
            Query typed = weighedWord(word(words, i, joined)).query();
            query.add(PlaceText.allowsTypo(words.get(i))
                    ? new DisjunctionMaxQuery(List.of(typed, typoQuery(words.get(i))), 0f)
                    : typed, BooleanClause.Occur.SHOULD);
        }
        return query.build();
    }

    private static Query typoQuery(String word) {
        return new BoostQuery(new FuzzyQuery(new Term(TEXT, word), 1, 1, MAX_FUZZY_EXPANSIONS, true),
                (float) PlaceText.TYPO);
    }

    /**
     * Only places that have these units as they are. Any place with a "Quán" and a 5 would otherwise use up the limit
     * before those in "Quận 5".
     */
    private static Query withUnits(Query words, List<NumberedUnit> units) {
        if (units.isEmpty()) {
            return words;
        }
        BooleanQuery.Builder query = new BooleanQuery.Builder().add(words, BooleanClause.Occur.MUST);
        for (NumberedUnit unit : units) {
            String joined = unit.kind() + unit.number();
            List<BytesRef> written = new ArrayList<>(List.of(new BytesRef(joined)));
            for (int digit = 0; unit.unfinished() && digit <= 9; digit++) {
                written.add(new BytesRef(joined + digit));
            }
            query.add(new TermInSetQuery(JOINED, written), BooleanClause.Occur.FILTER);
        }
        return query.build();
    }

    /** The best matches, and with an origin also the nearest ones, from one pass over all matches. */
    private void addBest(Query query, GeoPoint origin, int limit, Set<Integer> places) throws IOException {
        TopScoreDocCollectorManager best = new TopScoreDocCollectorManager(limit, limit);
        if (origin == null) {
            addAll(searcher.search(query, best), places);
            return;
        }
        Sort byDistance = new Sort(LatLonDocValuesField.newDistanceSort(POINT, origin.lat(), origin.lng()));
        Object[] found = searcher.search(query,
                new MultiCollectorManager(best, new TopFieldCollectorManager(byDistance, limit, limit)));
        addAll((TopDocs) found[0], places);
        addAll((TopDocs) found[1], places);
    }

    /**
     * Leaves places out before the best ones are picked. Otherwise places of another city could use up the limit and
     * those of the wanted city would never be seen.
     */
    private static Query filtered(Query words, AdminAreas wanted, Circle circle) {
        BooleanQuery.Builder query = new BooleanQuery.Builder().add(words, BooleanClause.Occur.MUST);
        wanted.current().forEach(unit -> limitTo(query, UNIT + unit.type(), unit.id()));
        wanted.old().forEach(unit -> limitTo(query, OLD_UNIT + unit.type(), unit.id()));
        if (circle != null) {
            query.add(LatLonPoint.newDistanceQuery(POINT, circle.center().lat(), circle.center().lng(),
                    circle.radiusKm() * 1000), BooleanClause.Occur.FILTER);
        }
        return query.build();
    }

    /**
     * Excludes places with another id. Those without one stay, nothing says that they are elsewhere, but places that are
     * known to have this id are picked first.
     */
    private static void limitTo(BooleanQuery.Builder query, String field, int id) {
        query.add(new BoostQuery(new ConstantScoreQuery(IntPoint.newExactQuery(field, id)), AREA_BOOST),
                BooleanClause.Occur.SHOULD);
        query.add(IntPoint.newRangeQuery(field, Integer.MIN_VALUE, id - 1), BooleanClause.Occur.MUST_NOT);
        if (id < Integer.MAX_VALUE) {
            query.add(IntPoint.newRangeQuery(field, id + 1, Integer.MAX_VALUE), BooleanClause.Occur.MUST_NOT);
        }
    }

    private static Word word(JoinedWords joined) {
        return new Word(joined.text(), joined.unfinished(), List.of(), joined.shortForm());
    }

    private static Word word(List<String> words, int position, List<JoinedWords> joined) {
        return new Word(words.get(position), position == words.size() - 1, joined.stream()
                .filter(together -> together.contains(position)).map(KeywordIndex::word).toList(), false);
    }

    private List<JoinedWords> known(List<JoinedWords> joined) throws IOException {
        List<JoinedWords> known = new ArrayList<>();
        for (JoinedWords together : joined) {
            Word word = word(together);
            Boolean exists = joinedWords.getIfPresent(word);
            if (exists == null) {
                exists = isIndexed(new Term(TEXT, word.text()), word.unfinished());
                joinedWords.put(word, exists);
            }
            if (exists) {
                known.add(together);
            }
        }
        return known;
    }

    private Weighed weigh(List<String> words, List<JoinedWords> joined) throws IOException {
        BooleanQuery.Builder anyWord = new BooleanQuery.Builder();
        BooleanQuery.Builder everyWord = new BooleanQuery.Builder();
        double[] wordWeights = new double[words.size()];
        boolean corrected = false;
        for (int i = 0; i < words.size(); i++) {
            WeighedWord word = weighedWord(word(words, i, joined));
            wordWeights[i] = word.weight();
            corrected |= word.corrected();
            anyWord.add(word.query(), BooleanClause.Occur.SHOULD);
            everyWord.add(word.query(), BooleanClause.Occur.MUST);
        }
        return new Weighed(anyWord.build(), everyWord.build(), wordWeights, corrected);
    }

    private WeighedWord weighedWord(Word word) throws IOException {
        WeighedWord cached = words.getIfPresent(word);
        if (cached != null) {
            return cached;
        }
        // Not computed inside the cache, which would hold a lock while other threads do the counting.
        String text = word.text();
        // The word as it was typed. Only when no place has it, as several words without a space or with a typo.
        List<Query> alternatives = termQueries(new Term(TEXT, text), word.unfinished());
        // A place with "HB24" has both words of "hb 24".
        for (Word joined : word.joined()) {
            List<Query> queries = termQueries(new Term(TEXT, joined.text()), joined.unfinished());
            // How many places write "HCM" says nothing about which of them are the best.
            alternatives.addAll(!joined.shortForm() ? queries : queries.stream()
                    .<Query>map(query -> new BoostQuery(new ConstantScoreQuery(query), SHORT_FORM_SCORE)).toList());
        }
        boolean corrected = alternatives.isEmpty();
        // "Zenmart" is "Zen Mart" too, but "tuấn" is not "tú an".
        boolean isBrand = Character.isLetter(text.charAt(0)) && !TextNormalizer.isSyllable(text);
        if ((corrected || isBrand) && PlaceText.canBeJoined(text)) {
            alternatives.addAll(termQueries(new Term(JOINED, text), word.unfinished()));
        }
        if (alternatives.isEmpty() && PlaceText.allowsTypo(text)) {
            alternatives.add(typoQuery(text));
        }
        Query query = searcher.rewrite(new DisjunctionMaxQuery(alternatives, 0f));
        WeighedWord weighed = new WeighedWord(query, rarity(searcher.count(query)), corrected);
        words.put(word, weighed);
        return weighed;
    }

    private static void addAll(TopDocs found, Set<Integer> places) {
        for (ScoreDoc hit : found.scoreDocs) {
            places.add(hit.doc);
        }
    }

    /** The term itself and, when it may be unfinished, the terms that start with it. Empty when there are none. */
    private List<Query> termQueries(Term term, boolean unfinished) throws IOException {
        List<Query> queries = new ArrayList<>();
        if (isIndexed(term, false)) {
            queries.add(new TermQuery(term));
        }
        if (unfinished && term.text().length() <= START_LENGTH) {
            // A start this short stands for thousands of words, too many to expand, so it has a field of its own.
            Term start = new Term(START, term.text());
            if (isIndexed(start, false)) {
                queries.add(new BoostQuery(new TermQuery(start), (float) PlaceText.UNFINISHED_WORD));
            }
        } else if (unfinished && isIndexed(term, true)) {
            queries.add(new BoostQuery(new PrefixQuery(term,
                    new MultiTermQuery.TopTermsBlendedFreqScoringRewrite(MAX_PREFIX_EXPANSIONS)),
                    (float) PlaceText.UNFINISHED_WORD));
        }
        return queries;
    }

    /**
     * Whether a place that is still there has the term, or a term that starts with it. Unlike the statistics of Lucene,
     * which count removed places too, so that words of removed places would keep typos from being corrected.
     */
    private boolean isIndexed(Term term, boolean prefix) throws IOException {
        for (LeafReaderContext segment : reader.leaves()) {
            Terms terms = segment.reader().terms(term.field());
            // No place has two words when there is nothing joined.
            if (terms == null) {
                continue;
            }
            TermsEnum all = terms.iterator();
            if (all.seekCeil(term.bytes()) == TermsEnum.SeekStatus.END) {
                continue;
            }
            Bits live = segment.reader().getLiveDocs();
            for (BytesRef found = all.term(); found != null
                    && (prefix ? StringHelper.startsWith(found, term.bytes()) : found.equals(term.bytes()));
                    found = prefix ? all.next() : null) {
                if (live == null || hasLiveDocument(all.postings(null, PostingsEnum.NONE), live)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean hasLiveDocument(PostingsEnum documents, Bits live) throws IOException {
        for (int doc = documents.nextDoc(); doc != DocIdSetIterator.NO_MORE_DOCS; doc = documents.nextDoc()) {
            if (live.get(doc)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The IDF of BM25. An unknown word gets 1: low enough for "chợ phượng hà nội" to find Chợ Phượng, high enough for
     * "hoa mai" plus an unknown word not to return every place.
     */
    private double rarity(int matches) {
        return matches == 0 ? 1 : Math.log(1 + (reader.numDocs() - matches + 0.5) / (matches + 0.5));
    }
}
