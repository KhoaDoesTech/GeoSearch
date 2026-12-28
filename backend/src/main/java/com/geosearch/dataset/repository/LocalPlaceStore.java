package com.geosearch.dataset.repository;

import com.geosearch.common.config.InvalidSettingException;
import com.geosearch.common.exception.ApiException;
import com.geosearch.common.exception.ErrorCode;
import com.geosearch.dataset.importer.PlaceImporter;
import com.geosearch.place.model.Place;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.StreamWriteFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Keeps the places on the disk of the server, as a JSON array of their columns, for installations without a database. A
 * change is written before it is confirmed, and the file is replaced as a whole, so that a crash leaves the previous one.
 * Without a directory they are only kept in memory.
 */
public class LocalPlaceStore implements PlaceStore {

    public static final String FILE = "places.json";
    private static final String DIRECTORY = "GEOSEARCH_DATA_DIR";
    private static final Logger log = LoggerFactory.getLogger(LocalPlaceStore.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** Null to keep the places in memory only. */
    private final Path file;
    private final PlaceImporter importer;
    /** The rows by id, in the order they were added. Null until read from the disk. Changed as a whole. */
    private Map<String, List<Place>> rows;
    /** The file as this server read or wrote it last, null before that. */
    private Version version;
    /** What the file had that cannot be used, null when nothing or after the next change. */
    private volatile String damage;

    public LocalPlaceStore(String directory, PlaceImporter importer) {
        this.file = directory.isBlank() ? null : InvalidSettingException.path(DIRECTORY, directory).resolve(FILE);
        this.importer = importer;
    }

    /** The file with the places that a server without a database saved in this directory, if there is one. */
    public static Optional<Path> savedIn(String directory) {
        return directory.isBlank()
                ? Optional.empty()
                : Optional.of(InvalidSettingException.path(DIRECTORY, directory).resolve(FILE)).filter(Files::exists);
    }

    @Override
    public Kind kind() {
        return file == null ? Kind.MEMORY : Kind.SERVER;
    }

    @Override
    public String description() {
        return file == null ? "memory only" : "file " + file;
    }

    @Override
    public String damage() {
        return damage;
    }

    @Override
    public Instant changedAt() {
        try {
            return file == null ? null : Files.getLastModifiedTime(file).toInstant();
        } catch (IOException e) {
            return null;
        }
    }

    @Override
    public synchronized PlaceImporter.Result read() {
        if (rows == null) {
            rows = load();
        }
        return result(rows);
    }

    @Override
    public synchronized PlaceImporter.Result upsert(List<Place> places) {
        Map<String, List<Place>> added = Place.byId(places);
        Map<String, List<Place>> next = new LinkedHashMap<>(current());
        // Replaced places keep their position, new ones come last.
        next.putAll(added);
        save(next);
        return result(added);
    }

    @Override
    public synchronized Removed remove(Collection<String> ids) {
        Map<String, List<Place>> next = new LinkedHashMap<>(current());
        int removed = 0;
        for (String id : ids) {
            List<Place> gone = next.remove(id);
            removed += gone == null ? 0 : gone.size();
        }
        if (removed > 0) {
            save(next);
        }
        return new Removed(removed, ids);
    }

    /** There is nothing to lose that was not uploaded here, so {@code deleteMissing} does not matter. */
    @Override
    public synchronized PlaceImporter.Result replace(List<Place> places, boolean deleteMissing) {
        Map<String, List<Place>> next = Place.byId(places);
        save(next);
        return result(next);
    }

    private Map<String, List<Place>> current() {
        read();
        return rows;
    }

    /** Time and size, both empty without a file. */
    private record Version(FileTime time, long size) {

        private static final Version NONE = new Version(null, 0);

        private static Version of(Path file) throws IOException {
            return Files.exists(file) ? new Version(Files.getLastModifiedTime(file), Files.size(file)) : NONE;
        }
    }

    private Map<String, List<Place>> load() {
        if (file == null) {
            return new LinkedHashMap<>();
        }
        try {
            version = Version.of(file);
            if (version.equals(Version.NONE)) {
                return new LinkedHashMap<>();
            }
            PlaceImporter.Result saved = importer.readJson(file);
            if (!saved.skipped().isEmpty()) {
                PlaceImporter.Skipped first = saved.skipped().getFirst();
                log.error("{} of the saved places cannot be used, such as number {}: {}", saved.skipped().size(),
                        first.row(), first.reason());
                damage = saved.skipped().size() + " of the saved places are damaged and are not searched. "
                        + keepCopy();
            }
            log.info("Restored {} places from {}", saved.places().size(), file);
            return Place.byId(saved.places());
        } catch (IOException e) {
            throw unusable("read", e);
        } catch (ApiException e) {
            if (e.code() == ErrorCode.DATA_TOO_LARGE) {
                // Nothing is wrong with the file, so it must not be replaced by the next change.
                throw e;
            }
            log.error("The saved places cannot be used: {}", e.getMessage());
            damage = "The saved places are damaged and are not searched. " + keepCopy();
            return new LinkedHashMap<>();
        }
    }

    /**
     * Of a file that cannot be used completely, because the next change overwrites it. One copy, however often read.
     *
     * @return what to do now
     */
    private String keepCopy() {
        try {
            Path copy = file.resolveSibling(
                    FILE + ".broken-" + Files.getLastModifiedTime(file).toInstant().getEpochSecond());
            Files.copy(file, copy, StandardCopyOption.REPLACE_EXISTING);
            log.warn("Copied the saved places to {}", copy);
            return "Restore a backup or load the places again. The damaged file is kept as " + copy.getFileName();
        } catch (IOException e) {
            throw unusable("copied", e);
        }
    }

    /** The server runs without them, and refuses changes, which would overwrite the file. */
    private ApiException unusable(String what, IOException error) {
        log.error("{} cannot be {}", file, what, error);
        return new ApiException(ErrorCode.SOURCE_UNAVAILABLE,
                "The places saved on the server cannot be " + what + ", see the server log", error);
    }

    private void save(Map<String, List<Place>> next) {
        if (file != null) {
            requireOwnFile();
            try {
                write(next);
                version = Version.of(file);
            } catch (IOException | RuntimeException e) {
                log.error("Cannot save the places to {}", file, e);
                throw new ApiException(ErrorCode.SOURCE_UNAVAILABLE,
                        "The places cannot be saved on the server, so nothing was changed. See the server log", e);
            }
        }
        rows = next;
        damage = null;
    }

    /** Another server with the same folder has its own places in memory, and would lose what this one writes over them. */
    private void requireOwnFile() {
        Version now;
        try {
            now = Version.of(file);
        } catch (IOException e) {
            throw unusable("read", e);
        }
        if (version != null && !now.equals(Version.NONE) && !now.equals(version)) {
            throw new ApiException(ErrorCode.SOURCE_UNAVAILABLE, "Another program changed the places saved on the server, "
                    + "perhaps a second GeoSearch in the same folder. Nothing was changed. Stop the other one and start "
                    + "this one again, or give it its own GEOSEARCH_DATA_DIR");
        }
    }

    private void write(Map<String, List<Place>> places) throws IOException {
        if (places.isEmpty()) {
            Files.deleteIfExists(file);
            return;
        }
        Files.createDirectories(file.getParent());
        Path temporary = file.resolveSibling(FILE + ".tmp");
        try {
            writeTo(temporary, places);
            try {
                Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException | RuntimeException e) {
            // Half of the places would fill what is left of a full disk.
            temporary.toFile().delete();
            throw e;
        }
    }

    private static void writeTo(Path temporary, Map<String, List<Place>> places) throws IOException {
        try (FileChannel channel = FileChannel.open(temporary, StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
            OutputStream out = new BufferedOutputStream(Channels.newOutputStream(channel));
            JSON.writer().without(StreamWriteFeature.AUTO_CLOSE_TARGET)
                    .writeValue(out, places.values().stream().flatMap(List::stream).map(Place::payload).toList());
            out.flush();
            // On disk before it takes the place of the previous file, so that a power cut cannot leave half of it.
            channel.force(true);
        }
    }

    private static PlaceImporter.Result result(Map<String, List<Place>> places) {
        List<Place> all = new ArrayList<>();
        places.values().forEach(all::addAll);
        return new PlaceImporter.Result(all, List.of());
    }
}
