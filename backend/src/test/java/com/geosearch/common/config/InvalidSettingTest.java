package com.geosearch.common.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.geosearch.GeoSearchApplication;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.diagnostics.FailureAnalysis;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.SpringApplication;

/** A wrong setting stops the server with one clear message instead of a stack trace. */
@ExtendWith(OutputCaptureExtension.class)
class InvalidSettingTest {

    @ParameterizedTest
    @CsvSource({
            "geosearch.synonyms-file, no-such-file.txt, GEOSEARCH_SYNONYMS_FILE",
            "geosearch.dataset.database.url, mysql://u:hidden@db/x, GEOSEARCH_DATABASE_URL",
    })
    void theServerSaysWhichOneItIs(String property, String value, String variable, CapturedOutput output) {
        assertThatThrownBy(() -> new SpringApplication(GeoSearchApplication.class)
                .run("--server.port=0", "--" + property + "=" + value));

        assertThat(output.getAll()).contains("APPLICATION FAILED TO START", variable + ": ", "Correct " + variable)
                .doesNotContain("hidden", "\tat ");
    }

    @Test
    void namesTheVariableAndWhatToDo() {
        InvalidSettingException error = new InvalidSettingException("GEOSEARCH_DATA_DIR", "This is no path");

        FailureAnalysis analysis = new InvalidSettingAnalyzer().analyze(new IllegalStateException(error));

        assertThat(analysis.getDescription()).isEqualTo("GEOSEARCH_DATA_DIR: This is no path");
        assertThat(analysis.getAction()).contains(".env", "check");
        assertThat(new InvalidSettingAnalyzer()
                .analyze(new InvalidSettingException("GEOSEARCH_SYNONYMS_FILE", "Line 3", "Correct the file.")).getAction())
                .startsWith("Correct the file.").doesNotContain(".env");
    }
}
