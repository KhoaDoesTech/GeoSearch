package com.geosearch.cli.command;

import com.geosearch.cli.config.Settings;
import com.geosearch.cli.support.DataFiles;
import com.geosearch.cli.support.DataFiles.DataFile;
import com.geosearch.cli.support.SharedIds;
import com.geosearch.cli.support.Terminal;
import com.geosearch.common.exception.ApiException;
import com.geosearch.dataset.importer.PlaceImporter;
import com.geosearch.dataset.model.PlaceColumn;
import com.geosearch.place.model.Place;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.stream.Collectors;
import org.springframework.util.unit.DataSize;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

@Command(name = "validate", header = "Reads data files as the server would and shows what it can use. Changes nothing.",
        description = {
            "Lists the rows that cannot be used, by the row numbers of the file. The exit code is 1 when there are "
                    + "any, so that a script can stop before it imports the file.",
            "",
            "Needs no running server."},
        footer = {"%nExamples:",
            "  ${COMMAND-FULL-NAME} places.xlsx",
            "  ${COMMAND-FULL-NAME} exports/*.csv --all"})
class ValidateCommand implements Callable<Integer> {

    private static final int SHOWN_ROWS = 20;

    private final Tool tool;

    @Parameters(arity = "1..*", paramLabel = "<file>",
            description = "Files as .xlsx, .csv or .json. - reads the standard input")
    private List<String> files;

    @Option(names = "--all", description = "List every row that cannot be used, not only the first " + SHOWN_ROWS)
    private boolean all;

    ValidateCommand(Tool tool) {
        this.tool = tool;
    }

    @Override
    public Integer call() throws IOException {
        List<DataFile> data = DataFiles.of(files, tool.folder());
        Settings settings = tool.settings().get();
        PlaceImporter importer = settings.importer();
        SharedIds sharedIds = new SharedIds();
        boolean complete = true;
        for (DataFile file : data) {
            complete &= validate(file, importer, sharedIds);
            settings.maxUploadSize().ifPresent(allowed -> warnAboutSize(file, allowed));
        }
        if (!sharedIds.isEmpty()) {
            tool.terminal().out().println(sharedIds + ". The file read last counts");
        }
        return complete ? 0 : 1;
    }

    private boolean validate(DataFile file, PlaceImporter importer, SharedIds sharedIds) throws IOException {
        Terminal terminal = tool.terminal();
        PlaceImporter.Result result;
        try (InputStream content = Files.newInputStream(file.path())) {
            result = importer.read(content);
        } catch (ApiException e) {
            terminal.out().println(file.name() + ": cannot be used. " + Terminal.printable(e.getMessage()));
            return false;
        }
        Set<String> ids = result.places().stream().map(Place::id).collect(Collectors.toSet());
        sharedIds.add(ids);
        terminal.out().printf(Locale.ROOT, "%s: %,d of %,d rows can be used, with %,d different ids%n",
                file.name(), result.places().size(), result.places().size() + result.skipped().size(), ids.size());
        showColumns(result.places());
        ServerCommand.showSkipped(terminal, result.skipped(), result.skipped().size(),
                all ? Integer.MAX_VALUE : SHOWN_ROWS);
        return result.skipped().isEmpty();
    }

    /** What the search reads, so that a misspelled column is noticed, and what is only kept. */
    private void showColumns(List<Place> places) {
        Set<String> names = new LinkedHashSet<>();
        places.forEach(place -> names.addAll(place.payload().keySet()));
        List<String> columns = List.copyOf(names);
        Map<PlaceColumn, Integer> positions = PlaceColumn.positions(columns);
        String used = positions.entrySet().stream()
                .map(entry -> columns.get(entry.getValue())
                        + " (" + entry.getKey().name().toLowerCase(Locale.ROOT).replace("_", "") + ")")
                .collect(Collectors.joining(", "));
        String kept = columns.stream()
                .filter(column -> !positions.containsValue(columns.indexOf(column)))
                .collect(Collectors.joining(", "));
        tool.terminal().out().println("  Columns read:  " + Terminal.printable(used));
        if (!kept.isEmpty()) {
            tool.terminal().out().println("  Columns kept:  " + Terminal.printable(kept));
        }
        if (!positions.containsKey(PlaceColumn.ADDRESS)) {
            tool.terminal().out().println("  There is no column Address, so places are only found by their names");
        }
    }

    private void warnAboutSize(DataFile file, DataSize allowed) {
        if (file.path().toFile().length() > allowed.toBytes()) {
            tool.terminal().out().println("  The file is too large to be sent to the server ("
                    + Sizes.text(allowed.toBytes()) + "). Put it into the import folder, or raise "
                    + "GEOSEARCH_MAX_UPLOAD_SIZE");
        }
    }
}
