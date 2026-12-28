package com.geosearch.dataset.repository;

import com.geosearch.common.config.InvalidSettingException;
import com.geosearch.common.exception.ApiException;
import com.geosearch.common.exception.ErrorCode;
import com.geosearch.dataset.importer.PlaceImporter;
import com.geosearch.place.model.Place;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Files of the server that are only read, such as exports of other systems: every .xlsx, .csv and .json file of the
 * import folder, or one configured file. Files are read in the order of their names, and a later one replaces the places
 * of an earlier one with the same id.
 *
 * <p>Not safe for concurrent use.
 */
public class ImportFiles {

    private static final Logger log = LoggerFactory.getLogger(ImportFiles.class);
    private static final List<String> EXTENSIONS = List.of(".xlsx", ".csv", ".json");

    private final Path path;
    private final PlaceImporter importer;
    /** What each file had when it was last read, kept while it cannot be read, such as while it is being copied. */
    private final Map<Path, PlaceImporter.Result> lastRead = new HashMap<>();

    /**
     * @param places of all files, by id
     * @param files the names of the files that were read
     * @param skipped rows that cannot be used, and files that cannot be read as row 0
     * @param error why files could not be read, null when all could
     */
    public record Read(Map<String, List<Place>> places, List<String> files, List<PlaceImporter.Skipped> skipped,
            String error) {

        public static final Read NONE = new Read(Map.of(), List.of(), List.of(), null);
    }

    public ImportFiles(String path, PlaceImporter importer) {
        this.path = InvalidSettingException.path("GEOSEARCH_IMPORT_PATH", path);
        this.importer = importer;
    }

    public Read read() {
        return read(UnaryOperator.identity());
    }

    /**
     * @param known swaps places for equal ones that are in memory already, so that they are not kept twice
     * @throws ApiException when there are files but none of them can be read, or when the folder that had files is gone,
     *         as a network share can be
     */
    public Read read(UnaryOperator<List<Place>> known) {
        Map<String, List<Place>> places = new LinkedHashMap<>();
        List<String> files = new ArrayList<>();
        List<PlaceImporter.Skipped> skipped = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        ApiException failure = null;
        boolean anyRead = false;
        Map<Path, PlaceImporter.Result> read = new HashMap<>();
        for (Path file : files()) {
            PlaceImporter.Result result;
            try {
                PlaceImporter.Result now = read(file);
                result = new PlaceImporter.Result(known.apply(now.places()), now.skipped());
                anyRead = true;
            } catch (ApiException e) {
                failure = failure == null ? e : failure;
                errors.add(e.getMessage());
                skipped.add(new PlaceImporter.Skipped(0, e.getMessage()));
                result = lastRead.get(file);
                if (result == null) {
                    continue;
                }
            }
            read.put(file, result);
            files.add(name(file));
            places.putAll(Place.byId(result.places()));
            String where = name(file) + ": ";
            result.skipped().forEach(row -> skipped.add(new PlaceImporter.Skipped(row.row(), where + row.reason())));
        }
        if (failure != null && !anyRead) {
            throw failure;
        }
        lastRead.clear();
        lastRead.putAll(read);
        return new Read(places, files, skipped, errors.isEmpty() ? null : String.join("; ", errors));
    }

    /**
     * The files of the folder in the order of their names, or the one configured file, which may not exist.
     *
     * @throws ApiException when the folder cannot be read
     */
    public List<Path> files() {
        if (Files.isDirectory(path)) {
            try (Stream<Path> entries = Files.list(path)) {
                return entries.filter(ImportFiles::isImported)
                        .sorted(Comparator.comparing(ImportFiles::name))
                        .toList();
            } catch (IOException e) {
                log.warn("Cannot read the folder {}", path, e);
                throw new ApiException(ErrorCode.SOURCE_UNAVAILABLE, "The import folder cannot be read", e);
            }
        }
        // A configured file is reported when it is missing. A folder that is not there just has nothing to read.
        if (hasExtension(path) || Files.exists(path)) {
            return List.of(path);
        }
        if (!lastRead.isEmpty()) {
            throw new ApiException(ErrorCode.SOURCE_UNAVAILABLE, "The import folder is gone");
        }
        return List.of();
    }

    private static boolean isImported(Path file) {
        String name = name(file);
        // "~$" files are the locks of Excel while a file is open.
        return !name.startsWith(".") && !name.startsWith("~$") && hasExtension(file) && Files.isRegularFile(file);
    }

    private static boolean hasExtension(Path file) {
        String name = name(file).toLowerCase(Locale.ROOT);
        return EXTENSIONS.stream().anyMatch(name::endsWith);
    }

    /** The file name, without the directories of the server. */
    private static String name(Path file) {
        return String.valueOf(file.getFileName());
    }

    /** A file that is being written would be read cut off, and the places after the cut would be removed. */
    private static void requireUnchanged(Path file, FileTime modified) throws IOException {
        if (!Files.getLastModifiedTime(file).equals(modified)) {
            throw new ApiException(ErrorCode.SOURCE_UNAVAILABLE,
                    "The file changed while it was read, sync again when it is complete");
        }
    }

    private PlaceImporter.Result read(Path file) {
        String name = name(file);
        try {
            FileTime modified = Files.getLastModifiedTime(file);
            PlaceImporter.Result result;
            try {
                result = importer.read(file);
            } catch (ApiException e) {
                requireUnchanged(file, modified);
                throw e;
            }
            requireUnchanged(file, modified);
            return result;
        } catch (ApiException e) {
            throw new ApiException(e.code(), name + ": " + e.getMessage(), e);
        } catch (NoSuchFileException e) {
            log.warn("{} does not exist", file);
            throw new ApiException(ErrorCode.SOURCE_UNAVAILABLE, "The file " + name + " does not exist", e);
        } catch (IOException e) {
            log.warn("Cannot read {}", file, e);
            throw new ApiException(ErrorCode.SOURCE_UNAVAILABLE, "The file " + name + " cannot be read", e);
        }
    }
}
