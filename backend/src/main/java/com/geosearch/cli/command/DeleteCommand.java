package com.geosearch.cli.command;

import com.geosearch.cli.client.Answer;
import com.geosearch.cli.client.GeoSearchClient;
import com.geosearch.dataset.dto.DatasetChangeResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import picocli.CommandLine.Command;
import picocli.CommandLine.Parameters;

@Command(name = "delete", header = "Deletes places by their ids from the running server.",
        description = {
            "Deletes a place with all its names, also from the database when there is one. It does not ask first and "
                    + "cannot be undone. Ids that do not exist are ignored; when none exists, the exit code is 1.",
            "",
            "Places of the import folder are deleted in their file, followed by: geosearch sync"},
        footer = {"%nExamples:",
            "  geosearch delete HM-00001 HM-00002",
            "  geosearch delete \"Store 7/A\"",
            "  geosearch delete -- -15              an id that starts with -"})
class DeleteCommand extends ServerCommand {

    /** Of the ids in one address. Servers and proxies usually take 8,000 characters. */
    private static final int MAX_LENGTH = 4_000;

    @Parameters(arity = "1..*", paramLabel = "<id>", description = "Ids of places, in quotes when they have spaces")
    private List<String> ids;

    DeleteCommand(Tool tool) {
        super(tool);
    }

    @Override
    int call(GeoSearchClient server) {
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
