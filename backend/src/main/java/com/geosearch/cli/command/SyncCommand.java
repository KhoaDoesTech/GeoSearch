package com.geosearch.cli.command;

import com.geosearch.cli.client.Answer;
import com.geosearch.cli.client.GeoSearchClient;
import com.geosearch.dataset.dto.DatasetChangeResponse;
import picocli.CommandLine.Command;

@Command(name = "sync", header = "Makes the running server read its import folder and database again.",
        description = "Use it after files in the import folder or rows of the database were changed. The exit code is "
                + "1 when a file or the database cannot be read. The server then keeps what it had.")
class SyncCommand extends ServerCommand {

    SyncCommand(Tool tool) {
        super(tool);
    }

    @Override
    int call(GeoSearchClient server) {
        Answer<DatasetChangeResponse> answer = server.sync();
        showChange("Sync", answer);
        showTotal(answer.value().places());
        // One unreadable file next to good ones is no error for the API, but it is for a nightly job.
        String error = server.status().value().syncError();
        if (error != null) {
            terminal().err().println("Not everything could be read: " + error);
            return 1;
        }
        return 0;
    }
}
