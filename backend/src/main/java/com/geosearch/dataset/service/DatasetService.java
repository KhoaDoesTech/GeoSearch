package com.geosearch.dataset.service;

import com.geosearch.common.exception.ApiException;
import com.geosearch.common.exception.ErrorCode;
import com.geosearch.dataset.config.DatasetProperties;
import com.geosearch.dataset.dto.DatasetChangeResponse;
import com.geosearch.dataset.importer.PlaceImporter;
import com.geosearch.dataset.repository.ImportFiles;
import com.geosearch.dataset.repository.PlaceStore;
import com.geosearch.place.model.Place;
import com.geosearch.search.engine.PlaceSearchEngine;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.stereotype.Service;

/**
 * The places that are searched: those of the store, which the API changes, and those of the import files, which are
 * only read. Where both have an id, the store counts.
 *
 * <p>A change is written to the store first and then searched, so that what is searched survives a restart. Changes are
 * made one at a time, in the order they arrive, so that a large file sent first cannot overwrite a small one sent after
 * it. Searches never wait for them.
 */
@Service
public class DatasetService {

    private static final Logger log = LoggerFactory.getLogger(DatasetService.class);
    private static final int MAX_SKIPPED_ROWS = 100;
    private static final int LOGGED_SKIPPED_ROWS = 5;
    private static final int SHOWN_IDS = 5;

    private final PlaceSearchEngine engine;
    private final PlaceImporter importer;
    private final PlaceStore store;
    private final MeterRegistry metrics;
    /** Null without an import path. */
    private final ImportFiles imports;
    /** Fair, so that changes are made in the order they arrive. */
    private final ReentrantLock changing = new ReentrantLock(true);
    private volatile ImportFiles.Read imported = ImportFiles.Read.NONE;
    private volatile Load load = new Load(null, null, 0);

    /**
     * The last time the import files and the database were read.
     *
     * @param at when that last worked, null before that
     * @param error why the last attempt failed, null when it worked
     * @param skippedRows rows that could not be used
     */
    private record Load(Instant at, String error, int skippedRows) {
    }

    /**
     * @param storage where changes are kept
     * @param hasSource whether there are files or a database to read again
     * @param files the names of the import files that are read
     * @param syncedAt when the files or database were last read, null before that or without them
     * @param syncError why the last read failed or what is wrong with the saved places, null when all is well
     * @param skippedRows rows of the files or database that cannot be used
     */
    public record Status(int places, Instant updatedAt, PlaceStore.Kind storage, boolean hasSource,
            List<String> files, Instant syncedAt, String syncError, int skippedRows) {
    }

    private interface Input {
        PlaceImporter.Result read() throws IOException;
    }

    public DatasetService(PlaceSearchEngine engine, PlaceImporter importer, PlaceStore store,
            DatasetProperties properties, MeterRegistry metrics) {
        this.engine = engine;
        this.importer = importer;
        this.store = store;
        this.metrics = metrics;
        this.imports = properties.importPath().isBlank()
                ? null
                : new ImportFiles(properties.importPath().strip(), importer);
        Gauge.builder("geosearch.places", engine, PlaceSearchEngine::size)
                .description("Rows that are searched")
                .register(metrics);
    }

    /** The places saved on the server, loaded before it takes requests. A database is read after the start. */
    @PostConstruct
    void restore() {
        if (store.kind() != PlaceStore.Kind.DATABASE) {
            try {
                engine.replace(store.read().places(), store.changedAt());
            } catch (ApiException e) {
                log.error("The places saved on the server cannot be searched: {}", e.getMessage());
                load = new Load(null, e.getMessage(), 0);
            }
        }
        engine.expectPlaces(needsLoading() || store.damage() != null);
    }

    /** Whether places have to be loaded after the start: those of a source, or saved ones that could not be read yet. */
    boolean needsLoading() {
        return hasSources() || load.error() != null;
    }

    private boolean hasSources() {
        return imports != null || store.kind() == PlaceStore.Kind.DATABASE;
    }

    public Status status() {
        PlaceSearchEngine.Status places = engine.status();
        Load last = load;
        return new Status(places.places(), places.updatedAt(), store.kind(), hasSources(), imported.files(),
                last.at(), last.error() == null ? store.damage() : last.error(), last.skippedRows());
    }

    /** The rows with this id, as they were read. Empty when there are none. */
    public List<Map<String, String>> find(String id) {
        List<Place> places = engine.find(id);
        // A place of a file keeps "007", one of a table with a number as id has "7".
        return (places.isEmpty() ? engine.find(store.storedId(id)) : places).stream().map(Place::payload).toList();
    }

    /**
     * Reads the import files and the database again. When the database or every file cannot be read, the places stay as
     * they were: half of the data would be worse than old data. A single unreadable file keeps its last content.
     *
     * @throws ApiException when there is neither, or they cannot be read
     */
    public DatasetChangeResponse sync() {
        if (!needsLoading()) {
            throw new ApiException(ErrorCode.NO_DATA_SOURCE,
                    "No import folder or database is configured to sync from. Change the places through the API");
        }
        Timer.Sample time = Timer.start(metrics);
        changing.lock();
        String outcome = "error";
        try {
            ImportFiles.Read files = readImports();
            PlaceImporter.Result stored = store.read();
            List<PlaceImporter.Skipped> skipped = new ArrayList<>(files.skipped());
            String source = files.files().isEmpty() ? "" : store.description() + ": ";
            stored.skipped().forEach(
                    row -> skipped.add(new PlaceImporter.Skipped(row.row(), source + row.reason())));
            PlaceSearchEngine.Change change = replaceAll(files.places(), stored.places());
            imported = files;
            load = new Load(Instant.now(), files.error(), skipped.size());
            log.info("Loaded {} places ({} files): {} added, {} replaced, {} removed, {} rows skipped",
                    change.places(), files.files().size(), change.added(), change.replaced(), change.removed(),
                    skipped.size());
            skipped.stream().limit(LOGGED_SKIPPED_ROWS)
                    .forEach(row -> log.warn("Skipped row {}: {}", row.row(), row.reason()));
            outcome = "success";
            return response(change, skipped);
        } catch (RuntimeException | OutOfMemoryError e) {
            throw failed(e);
        } finally {
            time.stop(Timer.builder("geosearch.load")
                    .description("Reading the import files and database")
                    .tag("outcome", outcome)
                    .register(metrics));
            changing.unlock();
        }
    }

    /** Until the database was read once, files that cannot be used must not keep its places from being searched. */
    private ImportFiles.Read readImports() {
        if (imports == null) {
            return ImportFiles.Read.NONE;
        }
        try {
            return imports.read(engine::known);
        } catch (ApiException e) {
            if (store.kind() != PlaceStore.Kind.DATABASE || load.at() != null) {
                throw e;
            }
            return new ImportFiles.Read(Map.of(), List.of(), List.of(new PlaceImporter.Skipped(0, e.getMessage())),
                    e.getMessage());
        }
    }

    /** Replaces the places with those of a .xlsx, .csv or .json file. When it cannot be used, nothing changes. */
    public DatasetChangeResponse replace(InputStream content, boolean deleteMissing) throws IOException {
        return replace(() -> importer.read(content), deleteMissing);
    }

    public DatasetChangeResponse replaceJson(InputStream body, boolean deleteMissing) throws IOException {
        return replace(() -> importer.readJson(body), deleteMissing);
    }

    public DatasetChangeResponse upsert(InputStream content) throws IOException {
        return upsert(() -> importer.read(content));
    }

    public DatasetChangeResponse upsertJson(InputStream body) throws IOException {
        return upsert(() -> importer.readJson(body));
    }

    /**
     * Removes the places with these ids. Ids that are not there are ignored.
     *
     * @throws ApiException when one of them comes from an import file, which is not changed here
     */
    public DatasetChangeResponse remove(Collection<String> ids) {
        changing.lock();
        try {
            List<String> read = ids.stream().filter(this::isOfAFile).limit(SHOWN_IDS).toList();
            if (!read.isEmpty()) {
                throw new ApiException(ErrorCode.DATASET_READ_ONLY, "These places come from the import files ("
                        + String.join(", ", imported.files()) + "), remove them there and sync: "
                        + String.join(", ", read));
            }
            PlaceStore.Removed stored = store.remove(ids);
            int removed = Math.max(stored.rows(), engine.remove(stored.ids()).removed());
            // Those of the import files that the removed ones had replaced.
            PlaceSearchEngine.Change change = engine.upsert(stored.ids().stream().distinct()
                    .flatMap(id -> imported.places().getOrDefault(id, List.of()).stream()).toList());
            return response(new PlaceSearchEngine.Change(change.places(), 0, 0, removed), List.of());
        } finally {
            changing.unlock();
        }
    }

    private boolean isOfAFile(String id) {
        return imported.places().containsKey(id) && imported.places().get(id).equals(engine.find(id));
    }

    /**
     * Removes every place that the API manages, so that only VietMap is searched. Those of the import files stay.
     *
     * @param confirmed whether the caller agrees, because it cannot be undone
     */
    public DatasetChangeResponse clear(boolean confirmed) throws IOException {
        if (!confirmed) {
            throw new ApiException(ErrorCode.DELETIONS_NOT_CONFIRMED,
                    "This deletes all places of the " + (store.kind() == PlaceStore.Kind.DATABASE ? "database" : "server")
                            + " and cannot be undone. Send confirm=true to delete them");
        }
        return replace(() -> new PlaceImporter.Result(List.of(), List.of()), true);
    }

    /**
     * Reads inside the lock, so that the order of the changes is the order in which they arrived, and so that only one
     * file at a time is in memory.
     */
    private DatasetChangeResponse upsert(Input input) throws IOException {
        changing.lock();
        try {
            PlaceImporter.Result read = input.read();
            List<Place> places = engine.known(read.places());
            engine.requireRoom(places);
            PlaceImporter.Result stored = store.upsert(places);
            List<PlaceImporter.Skipped> skipped = new ArrayList<>(read.skipped());
            skipped.addAll(stored.skipped());
            return response(engine.upsert(stored.places()), skipped);
        } finally {
            changing.unlock();
        }
    }

    private DatasetChangeResponse replace(Input input, boolean deleteMissing) throws IOException {
        changing.lock();
        try {
            PlaceImporter.Result read = input.read();
            List<Place> places = engine.known(read.places());
            engine.requireRoomToReplace(merged(imported.places(), places));
            PlaceImporter.Result stored = store.replace(places, deleteMissing);
            List<PlaceImporter.Skipped> skipped = new ArrayList<>(read.skipped());
            skipped.addAll(stored.skipped());
            return response(replaceAll(imported.places(), stored.places()), skipped);
        } finally {
            changing.unlock();
        }
    }

    private PlaceSearchEngine.Change replaceAll(Map<String, List<Place>> fromFiles, List<Place> stored) {
        PlaceSearchEngine.Change change = engine.replace(merged(fromFiles, stored));
        engine.expectPlaces(store.damage() != null);
        return change;
    }

    /** Keeps for the status what went wrong, without the details of the database or file system. */
    private ApiException failed(Throwable error) {
        ApiException failure = error instanceof ApiException api
                ? api
                : new ApiException(ErrorCode.SOURCE_UNAVAILABLE, "The places cannot be loaded, see the server log",
                        error);
        load = new Load(load.at(), failure.getMessage(), load.skippedRows());
        Throwable cause = NestedExceptionUtils.getMostSpecificCause(error);
        log.error("Could not load the places, they stay as they were: {}", failure.getMessage(),
                cause == error && error instanceof ApiException ? null : cause);
        return failure;
    }

    /** The places of the files whose id the store does not have, followed by those of the store. */
    private static List<Place> merged(Map<String, List<Place>> fromFiles, List<Place> stored) {
        if (fromFiles.isEmpty()) {
            return stored;
        }
        Set<String> ids = stored.stream().map(Place::id).collect(Collectors.toSet());
        return Stream.concat(
                fromFiles.entrySet().stream()
                        .filter(entry -> !ids.contains(entry.getKey()))
                        .flatMap(entry -> entry.getValue().stream()),
                stored.stream()).toList();
    }

    private DatasetChangeResponse response(PlaceSearchEngine.Change change, List<PlaceImporter.Skipped> skipped) {
        return new DatasetChangeResponse(change.places(), change.added(), change.replaced(), change.removed(),
                skipped.size(), List.copyOf(skipped.subList(0, Math.min(MAX_SKIPPED_ROWS, skipped.size()))),
                engine.status().updatedAt());
    }
}
