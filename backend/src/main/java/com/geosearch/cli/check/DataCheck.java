package com.geosearch.cli.check;

import com.geosearch.cli.config.Settings;
import com.geosearch.cli.support.SharedIds;
import com.geosearch.common.config.InvalidSettingException;
import com.geosearch.common.exception.ApiException;
import com.geosearch.common.exception.ErrorCode;
import com.geosearch.dataset.config.DatasetProperties;
import com.geosearch.dataset.importer.PlaceImporter;
import com.geosearch.dataset.repository.DatabasePlaceStore;
import com.geosearch.dataset.repository.ImportFiles;
import com.geosearch.dataset.repository.LocalPlaceStore;
import com.geosearch.place.model.Place;
import com.geosearch.search.engine.PlaceSearchEngine;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Reads the places as the server does at its start: the import files, and the database or the saved places. */
public final class DataCheck {

    private static final String IMPORT = "Import";
    private static final String DATABASE = "Database";
    private static final String STORAGE = "Storage";
    private static final String MEMORY = "Memory";
    private static final String DEFAULT_IMPORT_PATH = "import";
    /** The data can be fine: the server may have more memory than this command. */
    private static final String MORE_MEMORY = "Run the check with more memory, such as JAVA_TOOL_OPTIONS=-Xmx2g";
    private static final int SHOWN_ROWS = 5;
    private static final int SHOWN_FILES = 5;

    private final Settings settings;
    private final Report report;
    private final PlaceImporter importer;
    private final List<Place> places = new ArrayList<>();
    private boolean running;
    /** Whether some data did not fit into the memory, so that the rest says nothing. */
    private boolean incomplete;

    public DataCheck(Settings settings, Report report) {
        this.settings = settings;
        this.report = report;
        this.importer = settings.importer();
    }

    /** @param running whether the server has already loaded the data, so that there was enough memory */
    public void run(boolean running) throws IOException {
        this.running = running;
        DatasetProperties properties = settings.dataset().orElseThrow();
        if (properties.importPath().isBlank()) {
            report.ok(IMPORT, "No import folder is set");
        } else {
            checkImport(properties.importPath().strip());
        }
        if (properties.database().url().isBlank()) {
            checkStorage(properties.storageDir());
        } else {
            checkDatabase(properties);
            LocalPlaceStore.savedIn(properties.storageDir()).ifPresent(file -> report.warning(STORAGE,
                    file + " is not read, because there is a database",
                    "Import it once to keep its places, then delete it"));
        }
        if (!running && !incomplete && !places.isEmpty()) {
            checkMemory();
        }
    }

    private void checkImport(String configured) throws IOException {
        List<Path> files;
        try {
            files = new ImportFiles(configured, importer).files();
        } catch (ApiException | InvalidSettingException e) {
            report.problem(IMPORT, "GEOSEARCH_IMPORT_PATH cannot be read: " + configured,
                    "Give a folder or a file that the user of the server may read");
            return;
        }
        Path path = Path.of(configured).toAbsolutePath();
        if (files.isEmpty()) {
            if (Files.exists(path) || configured.equals(DEFAULT_IMPORT_PATH)) {
                report.ok(IMPORT, "No files in " + path);
            } else {
                report.warning(IMPORT, "There is no folder " + path + ", so nothing is read",
                        "Create it, or change GEOSEARCH_IMPORT_PATH");
            }
        }
        SharedIds sharedIds = new SharedIds();
        for (Path file : files) {
            checkFile(file, sharedIds);
        }
        if (!sharedIds.isEmpty()) {
            report.warning(IMPORT, sharedIds.toString(), "The last file by name counts. Keep each place in one file");
        }
        checkOtherFiles(path, files);
    }

    private void checkFile(Path file, SharedIds sharedIds) {
        try {
            // Alone, so that ids that several files have can be told.
            ImportFiles.Read read = new ImportFiles(file.toString(), importer).read();
            sharedIds.add(read.places().keySet());
            read.places().values().forEach(places::addAll);
            int rows = read.places().values().stream().mapToInt(List::size).sum();
            String found = String.format(Locale.ROOT, "%s, rows: %,d", file.getFileName(), rows);
            if (read.skipped().isEmpty()) {
                report.ok(IMPORT, found);
            } else {
                report.warning(IMPORT, found + String.format(Locale.ROOT, ", not usable: %,d",
                        read.skipped().size()), rows(read.skipped()));
            }
        } catch (ApiException e) {
            if (e.code() == ErrorCode.DATA_TOO_LARGE) {
                tooLarge(IMPORT, file.getFileName().toString(), e);
            } else {
                report.problem(IMPORT, e.getMessage(), "Repair the file or take it out of the folder");
            }
        }
    }

    /** Such as an old .xls, which looks as if it was read. */
    private void checkOtherFiles(Path folder, List<Path> files) throws IOException {
        if (!Files.isDirectory(folder)) {
            return;
        }
        try (Stream<Path> entries = Files.list(folder)) {
            List<String> others = entries.filter(Files::isRegularFile)
                    .filter(file -> !files.contains(file))
                    .map(file -> file.getFileName().toString())
                    .filter(name -> !name.startsWith(".") && !name.startsWith("~$"))
                    .sorted()
                    .toList();
            if (!others.isEmpty()) {
                report.warning(IMPORT, "Not read: " + others.stream().limit(SHOWN_FILES)
                        .collect(Collectors.joining(", ")) + (others.size() > SHOWN_FILES ? ", ..." : ""),
                        "Only .xlsx, .csv and .json files are read");
            }
        }
    }

    private void checkDatabase(DatasetProperties properties) {
        try {
            DatabasePlaceStore store =
                    new DatabasePlaceStore(properties.database(), properties.maxRows(), importer);
            PlaceImporter.Result stored = store.read();
            places.addAll(stored.places());
            String found = String.format(Locale.ROOT, "Table %s, rows: %,d", properties.database().table(),
                    stored.places().size());
            if (stored.skipped().isEmpty()) {
                report.ok(DATABASE, found);
            } else {
                report.warning(DATABASE, found + String.format(Locale.ROOT, ", not usable: %,d",
                        stored.skipped().size()), rows(stored.skipped()));
            }
            report.ok(DATABASE, store.writable()
                    ? "Changes are written to it"
                    : "Read only: its user may search but not change places");
        } catch (ApiException e) {
            if (e.code() == ErrorCode.DATA_TOO_LARGE) {
                tooLarge(DATABASE, "Table " + properties.database().table(), e);
            } else {
                report.problem(DATABASE, e.getMessage().replace(", see the server log", ""),
                        e.code() == ErrorCode.SOURCE_UNAVAILABLE
                                ? "Check GEOSEARCH_DATABASE_URL. From Docker, a database on this machine is "
                                        + "host.docker.internal"
                                : "The documentation describes the table");
            }
        } catch (InvalidSettingException e) {
            report.problem(DATABASE, e.variable() + ": " + e.getMessage(), null);
        }
    }

    private void checkStorage(String configured) throws IOException {
        if (configured.isBlank()) {
            report.warning(STORAGE, "Places that are added on the page or by programs are lost when the server stops",
                    "Set GEOSEARCH_DATA_DIR, or a database");
            return;
        }
        Path folder;
        try {
            folder = InvalidSettingException.path("GEOSEARCH_DATA_DIR", configured);
        } catch (InvalidSettingException e) {
            report.problem(STORAGE, e.variable() + ": " + e.getMessage(), "Give a folder that the server may write to");
            return;
        }
        if (!isWritable(folder)) {
            report.problem(STORAGE, "The server cannot write to " + folder,
                    "Give its user the permission, or change GEOSEARCH_DATA_DIR");
        }
        Path file = folder.resolve(LocalPlaceStore.FILE);
        if (!Files.exists(file)) {
            report.ok(STORAGE, "No saved places in " + folder);
            return;
        }
        String restore = "Restore it from a backup before the server starts";
        try {
            // Not through the store, which makes a copy of a damaged file.
            PlaceImporter.Result saved = importer.readSaved(Files.readAllBytes(file));
            places.addAll(saved.places());
            String found = String.format(Locale.ROOT, "%s, rows: %,d", file, saved.places().size());
            if (saved.skipped().isEmpty()) {
                report.ok(STORAGE, found);
            } else {
                report.problem(STORAGE, found + String.format(Locale.ROOT, ", damaged: %,d",
                        saved.skipped().size()), restore);
            }
        } catch (ApiException e) {
            if (e.code() == ErrorCode.DATA_TOO_LARGE) {
                tooLarge(STORAGE, file.toString(), e);
            } else {
                report.problem(STORAGE, file + " is damaged: " + e.getMessage(), restore);
            }
        } catch (IOException e) {
            report.problem(STORAGE, file + " cannot be read", "Give the user of the server the permission");
        }
    }

    /** By writing, because permissions alone do not tell, such as on a full or read-only disk. */
    private static boolean isWritable(Path folder) {
        Path existing = folder;
        while (existing != null && !Files.exists(existing)) {
            existing = existing.getParent();
        }
        try {
            Files.delete(Files.createTempFile(existing, "geosearch-check", null));
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    /** A running server can have more memory than this command. When it had too little, it says so itself. */
    private void tooLarge(String topic, String source, ApiException e) {
        incomplete = true;
        String found = source + " was not checked: " + e.getMessage();
        if (running) {
            report.warning(topic, found, MORE_MEMORY);
        } else {
            report.problem(topic, found, "The server needs more memory for it as well, or less data");
        }
    }

    private void checkMemory() {
        try {
            new PlaceSearchEngine().requireRoomToReplace(places);
            report.ok(MEMORY, String.format(Locale.ROOT, "Enough for the data, rows: %,d", places.size()));
        } catch (ApiException e) {
            report.problem(MEMORY, e.getMessage(), null);
        }
    }

    private static String rows(List<PlaceImporter.Skipped> skipped) {
        return skipped.stream().limit(SHOWN_ROWS)
                .map(row -> (row.row() == 0 ? "" : "Row " + row.row() + ", ") + row.reason())
                .collect(Collectors.joining("; ")) + (skipped.size() > SHOWN_ROWS ? "; ..." : "");
    }
}
