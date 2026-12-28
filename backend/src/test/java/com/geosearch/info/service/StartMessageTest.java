package com.geosearch.info.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.geosearch.vietmap.config.VietmapProperties;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.mock.env.MockEnvironment;

@ExtendWith(OutputCaptureExtension.class)
class StartMessageTest {

    private static final Resource PAGE = new ByteArrayResource(new byte[0]);

    private final MockEnvironment environment = new MockEnvironment().withProperty("local.server.port", "8081");

    @Test
    void namesTheAddressesAndWhereToGetAKey(CapturedOutput output) {
        message("", PAGE, true, true).write();

        assertThat(output).contains("Web page:  http://localhost:8081", "http://localhost:8081/api/v1/autocomplete",
                "http://localhost:8081/scalar", "https://maps.vietmap.vn/console-v2/register");
    }

    @Test
    void leavesOutWhatIsNotThere(CapturedOutput output) {
        message("secret-key", new ClassPathResource("no-such-page.html"), true, false).write();
        message("secret-key", PAGE, false, false).write();

        assertThat(output).contains("API: ").doesNotContain("Web page", "scalar", "VietMap", "secret-key");
    }

    @Test
    void isSilentWithoutAServer(CapturedOutput output) {
        new StartMessage(new MockEnvironment(), vietmap(""), PAGE, true, true).write();

        assertThat(output).isEmpty();
    }

    @Test
    void tellsHowToStopItAndKeepsItsProcess(CapturedOutput output, @TempDir Path folder) throws IOException {
        environment.setProperty("logging.file.name", folder.resolve("geosearch.log").toString());

        message("", PAGE, true, true).write();

        assertThat(output).contains("stop --port 8081");
        assertThat(folder.resolve("geosearch-8081.pid")).hasContent(Long.toString(ProcessHandle.current().pid()));
    }

    @Test
    void startsWithoutAFolderForTheProcess(CapturedOutput output, @TempDir Path folder) {
        environment.setProperty("logging.file.name", folder.resolve("missing/geosearch.log").toString());

        message("", PAGE, true, true).write();

        assertThat(output).contains("Web page: ").doesNotContain("stop --port");
    }

    private StartMessage message(String key, Resource page, boolean pageEnabled, boolean apiDocs) {
        return new StartMessage(environment, vietmap(key), page, pageEnabled, apiDocs);
    }

    private static VietmapProperties vietmap(String key) {
        Duration any = Duration.ofSeconds(1);
        return new VietmapProperties(key, "http://localhost", any, any, any);
    }
}
