package com.geosearch.cli.command;

import com.geosearch.cli.client.Answer;
import com.geosearch.cli.client.GeoSearchClient;
import com.geosearch.cli.client.ServerException;
import com.geosearch.cli.support.DataFiles;
import com.geosearch.cli.support.DataFiles.DataFile;
import com.geosearch.dataset.dto.DatasetChangeResponse;
import com.geosearch.dataset.dto.DatasetStatusResponse;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.ParameterException;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

@Command(name = "import", header = "Adds places from files to the running server, and updates those with the same id.",
        description = {
            "Several files are sent one after the other. When the server refuses one, the others are still sent and "
                    + "the exit code is 1. Rows that cannot be used are skipped and listed.",
            "",
            "--replace takes one file only: with several, each would delete the places of the one before. Put all "
                    + "places into one file, or put the files into the import folder and run:",
            "  ${ROOT-COMMAND-NAME} sync",
            "",
            "The admin key is read from GEOSEARCH_ADMIN_KEY, in .env or as a variable."},
        footer = {"%nExamples:",
            "  ${COMMAND-FULL-NAME} places.xlsx",
            "  ${COMMAND-FULL-NAME} exports/*.csv",
            "  ${COMMAND-FULL-NAME} --replace all-places.csv"})
class ImportCommand extends ServerCommand {

    @Spec
    private CommandSpec spec;

    @Parameters(arity = "1..*", paramLabel = "<file>",
            description = "Files as .xlsx, .csv or .json. - reads the standard input")
    private List<String> files;

    @Option(names = "--replace",
            description = "Replace all places: those that are not in the file are removed. Places of the import folder "
                    + "stay")
    private boolean replace;

    @Option(names = "--delete-missing",
            description = "With --replace: agree that rows of the database that are not in the file are deleted")
    private boolean deleteMissing;

    ImportCommand(Tool tool) {
        super(tool);
    }

    @Override
    int call(GeoSearchClient server) throws IOException {
        List<DataFile> data = DataFiles.of(files, tool().folder());
        if (deleteMissing && !replace) {
            throw new ParameterException(spec.commandLine(), "--delete-missing only works together with --replace");
        }
        if (replace && data.size() > 1) {
            throw new ParameterException(spec.commandLine(),
                    "--replace takes one file: with several, each would delete the places of the one before");
        }
        DatasetStatusResponse status = server.status().value();
        if (StatusCommand.isLoading(status)) {
            terminal().err().println("The server is still reading its data and takes the files after that.");
        }
        int places = status.places();
        int refused = 0;
        for (DataFile file : data) {
            try {
                Answer<DatasetChangeResponse> answer = send(server, file, status.maxFileSize());
                places = answer.value().places();
                showChange(file.name(), answer);
            } catch (ServerException e) {
                if (!e.isAboutTheData() || data.size() == 1) {
                    throw e;
                }
                refused++;
                if (e.body() != null) {
                    show(new Answer<>(e.body(), e), () -> { });
                }
                terminal().err().println(file.name() + ": " + e.getMessage());
            }
        }
        showTotal(places);
        return refused == 0 ? 0 : 1;
    }

    private Answer<DatasetChangeResponse> send(GeoSearchClient server, DataFile file, long maxSize) throws IOException {
        long size = Files.size(file.path());
        if (size > maxSize) {
            throw ServerException.tooLarge(Sizes.text(size), Sizes.text(maxSize));
        }
        String progress = "Sending " + file.name() + " (" + Sizes.text(size) + ") ...";
        terminal().progress(progress);
        try {
            return replace ? server.replace(file.path(), deleteMissing) : server.upsert(file.path());
        } finally {
            terminal().endProgress(progress);
        }
    }
}
