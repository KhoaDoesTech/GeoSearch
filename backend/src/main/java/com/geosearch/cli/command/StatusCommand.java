package com.geosearch.cli.command;

import com.geosearch.cli.client.Answer;
import com.geosearch.cli.client.GeoSearchClient;
import com.geosearch.common.config.Program;
import com.geosearch.dataset.dto.DatasetStatusResponse;
import com.geosearch.info.dto.InfoResponse;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import picocli.CommandLine.Command;

@Command(name = "status", header = "Shows what the running server holds and how it is set up.",
        description = "The exit code is 0 when the server answers and has read its data, and 1 when it does not "
                + "answer, is still reading, or could not read its import folder or database.")
class StatusCommand extends ServerCommand {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss xxx", Locale.ROOT);

    StatusCommand(Tool tool) {
        super(tool);
    }

    @Override
    int call(GeoSearchClient server) {
        Answer<DatasetStatusResponse> answer = server.status();
        DatasetStatusResponse status = answer.value();
        show(answer, () -> terminal().table(describe(server.url(), server.info().value(), status)));
        return isLoading(status) || status.syncError() != null ? 1 : 0;
    }

    /** At the start, before the import folder or database was read for the first time. */
    static boolean isLoading(DatasetStatusResponse status) {
        return status.hasSource() && status.syncedAt() == null && status.syncError() == null;
    }

    private static List<List<String>> describe(String url, InfoResponse info, DatasetStatusResponse status) {
        List<List<String>> rows = new ArrayList<>();
        rows.add(List.of("Server", "GeoSearch " + info.version() + " at " + url));
        rows.add(List.of("Rows", String.format(Locale.ROOT, "%,d", status.places())
                + (isLoading(status) ? ", still reading the data" : "")));
        rows.add(List.of("Last change", time(status.updatedAt())));
        rows.add(List.of("Changes go to", switch (status.storage()) {
            case "database" -> "the database";
            case "memory" -> "memory only, a restart loses them";
            default -> "the server";
        }));
        if (status.hasSource()) {
            rows.add(List.of("Import files", status.files().isEmpty() ? "none" : String.join(", ", status.files())));
            rows.add(List.of("Last read", time(status.syncedAt())));
            rows.add(List.of("Skipped rows", status.skippedRows() == 0
                    ? "0"
                    : String.format(Locale.ROOT, "%,d, listed by: %s", status.skippedRows(), Program.call("check"))));
        }
        if (status.syncError() != null) {
            rows.add(List.of("Problem", status.syncError()));
        }
        rows.add(List.of("VietMap", info.vietmapEnabled() ? "on" : "off, no key"));
        rows.add(List.of("Admin key", info.adminKeyRequired() ? "needed for changes" : "not set, everyone can change"));
        rows.add(List.of("Largest file", Sizes.text(status.maxFileSize())));
        return rows;
    }

    private static String time(Instant time) {
        return time == null ? "never" : TIME.format(time.atZone(ZoneId.systemDefault()));
    }
}
