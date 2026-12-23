package com.geosearch.cli.command;

import com.geosearch.cli.client.Answer;
import com.geosearch.cli.client.GeoSearchClient;
import com.geosearch.cli.support.Terminal;
import com.geosearch.dataset.dto.DatasetChangeResponse;
import com.geosearch.dataset.importer.PlaceImporter;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import picocli.CommandLine.Mixin;

/** A command that calls a running server and shows its answer to a person or, as JSON, to a program. */
abstract class ServerCommand implements Callable<Integer> {

    private static final int SHOWN_ROWS = 10;

    @Mixin
    private ServerOptions options;

    private final Tool tool;

    ServerCommand(Tool tool) {
        this.tool = tool;
    }

    @Override
    public final Integer call() throws Exception {
        return call(options.client(tool));
    }

    /** @return the exit code */
    abstract int call(GeoSearchClient server) throws Exception;

    final Tool tool() {
        return tool;
    }

    final Terminal terminal() {
        return tool.terminal();
    }

    final <T> void show(Answer<T> answer, Runnable text) {
        if (options.json()) {
            terminal().out().println(answer.json());
        } else {
            text.run();
        }
    }

    final void showChange(String what, Answer<DatasetChangeResponse> answer) {
        DatasetChangeResponse change = answer.value();
        show(answer, () -> {
            terminal().out().printf(Locale.ROOT, "%s: added %,d, replaced %,d, removed %,d, skipped %,d%n", what,
                    change.added(), change.replaced(), change.removed(), change.skipped());
            showSkipped(terminal(), change.skippedRows(), change.skipped(), SHOWN_ROWS);
        });
    }

    final void showTotal(int places) {
        showText(String.format(Locale.ROOT, "Rows that are searched now: %,d", places));
    }

    /** Only for a person: a program gets the JSON alone. */
    final void showText(String text) {
        if (!options.json()) {
            terminal().out().println(text);
        }
    }

    /** @param total which can be more than were listed */
    static void showSkipped(Terminal terminal, List<PlaceImporter.Skipped> rows, int total, int shown) {
        rows.stream().limit(shown).forEach(row ->
                // Row 0 is a whole file.
                terminal.out().println("  " + (row.row() == 0 ? "" : "Row " + row.row() + ": ")
                        + Terminal.printable(row.reason())));
        int more = total - Math.min(shown, rows.size());
        if (more > 0) {
            terminal.out().printf(Locale.ROOT, "  ... and %,d more%n", more);
        }
    }
}
