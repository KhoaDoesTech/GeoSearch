package com.geosearch.cli.check;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.geosearch.cli.config.Settings;
import com.geosearch.cli.support.Terminal;
import com.geosearch.common.exception.ApiException;
import com.geosearch.common.exception.ErrorCode;
import com.geosearch.dataset.config.DatasetProperties;
import com.geosearch.dataset.importer.PlaceImporter;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DataCheckTest {

    @TempDir
    private Path folder;

    /** The server that starts later would fail as well, but a running one has read the places already. */
    @Test
    void dataThatDoNotFitAreOnlyAProblemWhenTheServerIsNotRunning() throws IOException {
        assertThat(check(false)).contains("PROBLEM  Storage", "was not checked: Not enough memory",
                "The server needs more memory").doesNotContain("damaged", "Enough for the data");
        assertThat(check(true)).contains("WARNING  Storage", "JAVA_TOOL_OPTIONS=-Xmx2g").doesNotContain("PROBLEM");
    }

    private String check(boolean running) throws IOException {
        Files.writeString(folder.resolve("places.json"), "[]");
        PlaceImporter importer = mock(PlaceImporter.class);
        when(importer.readSaved(any())).thenThrow(new ApiException(ErrorCode.DATA_TOO_LARGE, "Not enough memory"));
        Settings settings = mock(Settings.class);
        when(settings.importer()).thenReturn(importer);
        when(settings.dataset()).thenReturn(Optional.of(new DatasetProperties(1_000, 50, folder.toString(), "",
                new DatasetProperties.Database("", "places", Duration.ofMinutes(1)))));
        StringWriter out = new StringWriter();
        PrintWriter writer = new PrintWriter(out, true);
        new DataCheck(settings, new Report(new Terminal(writer, writer, false))).run(running);
        return out.toString();
    }
}
