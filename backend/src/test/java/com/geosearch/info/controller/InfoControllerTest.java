package com.geosearch.info.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.geosearch.common.config.ApiProperties;
import com.geosearch.info.dto.InfoResponse;
import com.geosearch.vietmap.config.VietmapProperties;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.info.BuildProperties;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class InfoControllerTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void everyoneMayAskAndNoKeyIsShown() throws Exception {
        mvc.perform(get("/api/v1/info"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$.version").isNotEmpty())
                .andExpect(jsonPath("$.vietmap_enabled").value(false))
                .andExpect(jsonPath("$.admin_key_required").value(true))
                .andExpect(jsonPath("$.api_docs_enabled").value(true));
    }

    @ParameterizedTest
    @CsvSource({
            "key, admin, true,  true,  true",
            "'',  '',    false, false, false",
            "' ', ' ',   false, false, true",
    })
    void saysWhatIsSetUp(String vietmapKey, String adminKey, boolean vietmap, boolean admin, boolean apiDocs) {
        Properties build = new Properties();
        build.setProperty("version", "1.2.0");

        assertThat(info(Optional.of(new BuildProperties(build)), vietmapKey, adminKey, apiDocs))
                .isEqualTo(new InfoResponse("1.2.0", vietmap, admin, apiDocs));
    }

    @Test
    void hasAVersionWithoutABuild() {
        assertThat(info(Optional.empty(), "", "", true).version()).isEqualTo("dev");
    }

    private static InfoResponse info(
            Optional<BuildProperties> build, String vietmapKey, String adminKey, boolean apiDocs) {
        Duration any = Duration.ofSeconds(1);
        return new InfoController(build, new VietmapProperties(vietmapKey, "http://localhost", any, any, any),
                new ApiProperties(0, 0, adminKey, List.of()), apiDocs).info();
    }
}
