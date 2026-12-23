package com.geosearch.dataset.controller;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.geosearch.support.AdminKeyHeader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/** The dataset API when places also come from a file on the server. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(AdminKeyHeader.class)
class DatasetSyncApiTest {

    @TempDir
    private static Path folder;

    @Autowired
    private MockMvc mvc;

    @DynamicPropertySource
    static void file(DynamicPropertyRegistry properties) throws IOException {
        Path file = folder.resolve("places.csv");
        Files.writeString(file, "Id,Name,Point\na,Chợ Mới,\"10,105\"\n", StandardCharsets.UTF_8);
        properties.add("geosearch.dataset.import-path", folder::toString);
    }

    @Test
    void keepsThePlacesOfTheFileAndAddsOthers() throws Exception {
        mvc.perform(post("/api/v1/dataset/sync")).andExpect(status().isOk()).andExpect(jsonPath("$.places").value(1));
        mvc.perform(post("/api/v1/dataset/places").contentType(MediaType.APPLICATION_JSON)
                        .content("[{\"Id\":\"b\",\"Name\":\"Chợ Cũ\",\"Point\":\"10,105\"}]"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.places").value(2));

        mvc.perform(get("/api/v1/dataset")).andExpect(jsonPath("$.files[0]").value("places.csv"))
                .andExpect(jsonPath("$.storage").value("memory"))
                .andExpect(jsonPath("$.has_source").value(true))
                .andExpect(jsonPath("$.synced_at").isNotEmpty())
                .andExpect(jsonPath("$.sync_error").isEmpty());
        mvc.perform(delete("/api/v1/dataset/places/a")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DATASET_READ_ONLY"));
        mvc.perform(delete("/api/v1/dataset/places/b")).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/search").param("text", "cho"))
                .andExpect(jsonPath("$.results", hasSize(1)));
        mvc.perform(get("/actuator/health/readiness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }
}
