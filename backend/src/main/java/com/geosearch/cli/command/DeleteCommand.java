package com.geosearch.cli.command;

import com.geosearch.cli.client.Answer;
import com.geosearch.cli.client.GeoSearchClient;
import com.geosearch.common.config.Program;
import com.geosearch.dataset.dto.DatasetChangeResponse;
import com.geosearch.dataset.dto.DatasetStatusResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.ParameterException;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

@Command(name = "delete", header = "Deletes places by their ids, or all places, from the running server.",
        description = {
            "Deletes a place with all its names, also from the database when there is one. It does not ask first and "
                    + "cannot be undone. Ids that do not exist are ignored; when none exists, the exit code is 1.",
            "",
            "--all deletes every place, so that only VietMap is searched. It needs --yes.",
            "",
            "Places of the import folder are deleted in their file. Then run:",
            "  ${ROOT-COMMAND-NAME} sync"},
        footer = {"%nExamples:",
            "  ${COMMAND-FULL-NAME} HM-00001 HM-00002",
            "  ${COMMAND-FULL-NAME} \"Store 7/A\"",
            "  ${COMMAND-FULL-NAME} -- -15              an id that starts with -",
            "  ${COMMAND-FULL-NAME} --all --yes"})
class DeleteCommand extends ServerCommand {

    /** Of the ids in one address. Servers and proxies usually take 8,000 characters. */
    private static final int MAX_LENGTH = 4_000;

    @Spec
    private CommandSpec spec;

    @Parameters(arity = "0..*", paramLabel = "<id>", description = "Ids of places, in quotes when they have spaces")
    private List<String> ids = List.of();

    @Option(names = "--all", description = "Delete every place, also from the database when there is one")
    private boolean all;

    @Option(names = "--yes", description = "With --all: agree that this cannot be undone")
    private boolean confirmed;

    DeleteCommand(Tool tool) {
        super(tool);
    }

    @Override
    int call(GeoSearchClient server) {
        if (all == !ids.isEmpty()) {
            throw new ParameterException(spec.commandLine(), "Give the ids of places, or --all");
        }
        return all ? deleteAll(server) : delete(server);
    }

    private int deleteAll(GeoSearchClient server) {
        DatasetStatusResponse status = server.status().value();
        if (!confirmed) {
            throw new ParameterException(spec.commandLine(), String.format(Locale.ROOT,
                    "This deletes all places of the %s (rows that are searched now: %,d) and cannot be undone. "
                            + "Add --yes to delete them",
                    status.storage().equals("database") ? "database" : "server", status.places()));
        }
        Answer<DatasetChangeResponse> answer = server.deleteAll();
        int left = answer.value().places();
        show(answer, () -> { });
        showText(String.format(Locale.ROOT, "Deleted rows: %,d", answer.value().removed()));
        showTotal(left);
        if (left > 0) {
            terminal().err().println("The others come from the import folder. Take the files away, then run: "
                    + Program.call("sync"));
        }
        return 0;
    }

    private int delete(GeoSearchClient server) {
        int removed = 0;
        int places = 0;
        for (List<String> part : parts(ids)) {
            Answer<DatasetChangeResponse> answer = server.delete(part);
            removed += answer.value().removed();
            places = answer.value().places();
            show(answer, () -> { });
        }
        if (removed == 0) {
            terminal().err().println(ids.size() == 1
                    ? "There is no place with this id"
                    : "There is no place with one of these ids");
            return 1;
        }
        showText(String.format(Locale.ROOT, "Deleted rows: %,d", removed));
        showTotal(places);
        return 0;
    }

    static List<List<String>> parts(List<String> ids) {
        List<List<String>> parts = new ArrayList<>();
        int length = MAX_LENGTH;
        for (String id : ids) {
            int added = GeoSearchClient.idParameter(id).length() + 1;
            if (length + added > MAX_LENGTH) {
                parts.add(new ArrayList<>());
                length = 0;
            }
            parts.getLast().add(id);
            length += added;
        }
        return parts;
    }
}
