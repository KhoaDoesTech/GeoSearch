package com.geosearch.cli.command;

import com.geosearch.cli.client.Answer;
import com.geosearch.cli.client.GeoSearchClient;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import tools.jackson.databind.JsonNode;

@Command(name = "search", header = "Searches as applications do, to see whether places are found.",
        description = "Best result first. With a VietMap key each search counts for its quota, unless --sources "
                + "dataset is given.",
        footer = {"%nExamples:",
            "  ${COMMAND-FULL-NAME} nha thuoc tran phu",
            "  ${COMMAND-FULL-NAME} \"197 Trần Phú\" --focus 10.776,106.700 --limit 5"})
class SearchCommand extends ServerCommand {

    @Parameters(arity = "1..*", paramLabel = "<text>", description = "Name, address or a part of one")
    private List<String> text;

    @Option(names = "--limit", paramLabel = "<n>", defaultValue = "10",
            description = "Most results to show. Default: ${DEFAULT-VALUE}")
    private int limit;

    @Option(names = "--focus", paramLabel = "<lat,lng>",
            description = "Position of the user, nearer places rank higher")
    private String focus;

    @Option(names = "--sources", paramLabel = "<names>", description = "dataset (your places), vietmap or both. "
            + "Default: both")
    private String sources;

    SearchCommand(Tool tool) {
        super(tool);
    }

    @Override
    int call(GeoSearchClient server) {
        Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("text", String.join(" ", text));
        parameters.put("limit", Integer.toString(limit));
        if (focus != null) {
            parameters.put("focus", focus);
        }
        if (sources != null) {
            parameters.put("sources", sources);
        }
        Answer<JsonNode> answer = server.autocomplete(parameters);
        show(answer, () -> terminal().table(table(answer.value().path("results"))));
        note("Your places could not be searched: ", answer.value().path("dataset_error"));
        note("Without results of VietMap: ", answer.value().path("vietmap_error"));
        return 0;
    }

    private void note(String what, JsonNode error) {
        if (error.isString()) {
            terminal().err().println(what + error.asString());
        }
    }

    private static List<List<String>> table(JsonNode results) {
        if (results.isEmpty()) {
            return List.of(List.of("Nothing was found"));
        }
        List<List<String>> rows = new ArrayList<>();
        rows.add(List.of("#", "Id", "Name", "Address"));
        for (JsonNode place : results) {
            rows.add(List.of(Integer.toString(rows.size()),
                    place.path("source").asString("").equals("dataset") ? place.path("ref_id").asString("") : "(VietMap)",
                    place.path("name").asString(""), place.path("address").asString("")));
        }
        return rows;
    }
}
