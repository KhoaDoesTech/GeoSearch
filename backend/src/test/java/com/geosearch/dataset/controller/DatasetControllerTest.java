package com.geosearch.dataset.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.geosearch.support.AdminKeyHeader;
import com.geosearch.support.SampleData;
import jakarta.servlet.MultipartConfigElement;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import org.dhatim.fastexcel.Workbook;
import org.dhatim.fastexcel.Worksheet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest(properties = "geosearch.api.changes-per-minute=0",
        webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import(AdminKeyHeader.class)
class DatasetControllerTest {

    private static final long MAX_UPLOAD = 20 << 20;
    @TestBean
    private MultipartConfigElement uploads;

    private static MultipartConfigElement uploads() {
        return new MultipartConfigElement(System.getProperty("java.io.tmpdir"), MAX_UPLOAD, MAX_UPLOAD, 0);
    }

    private static final String MISSING_COLUMNS = "The columns Id, Name and Point are required (Lat and Lng can be "
            + "used instead of Point). The columns found are: ";

    @Autowired
    private MockMvc mvc;

    @LocalServerPort
    private int port;

    private ResultActions upload(byte[] content) throws Exception {
        return mvc.perform(multipart(HttpMethod.PUT, "/api/v1/dataset")
                .file(new MockMultipartFile("file", "places.xlsx", null, content)));
    }

    private ResultActions json(MockHttpServletRequestBuilder request, String body) throws Exception {
        return mvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions search(String query) throws Exception {
        return mvc.perform(get("/api/v1/search").param("text", query)).andExpect(status().isOk());
    }

    private static byte[] excel(String[]... rows) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Workbook workbook = new Workbook(out, "test", "1.0")) {
            Worksheet sheet = workbook.newWorksheet("Sheet1");
            for (int r = 0; r < rows.length; r++) {
                for (int c = 0; c < rows[r].length; c++) {
                    sheet.value(r, c, rows[r][c]);
                }
            }
        }
        return out.toByteArray();
    }

    @Test
    @DirtiesContext(methodMode = DirtiesContext.MethodMode.BEFORE_METHOD)
    void startsWithoutPlaces() throws Exception {
        mvc.perform(get("/api/v1/dataset")).andExpect(status().isOk())
                .andExpect(jsonPath("$.places").value(0))
                .andExpect(jsonPath("$.storage").value("memory"))
                .andExpect(jsonPath("$.has_source").value(false))
                .andExpect(jsonPath("$.files").isEmpty())
                .andExpect(jsonPath("$.synced_at").isEmpty());
        search("cho phuong").andExpect(jsonPath("$.results", hasSize(0)));
    }

    @Test
    void uploadedPlacesCanBeSearchedAtOnce() throws Exception {
        upload(SampleData.open().readAllBytes())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.places").value(108))
                .andExpect(jsonPath("$.skipped_rows", hasSize(0)));

        mvc.perform(get("/api/v1/dataset")).andExpect(jsonPath("$.places").value(108));
        search("cho phuong").andExpect(jsonPath("$.results[0].name").value("Nhà Thuốc Hoa Mai Chợ Phượng Vĩ"))
                .andExpect(jsonPath("$.results[0].source").value("dataset"))
                .andExpect(jsonPath("$.results[0].ref_id").value("HM-001"));
    }

    @Test
    void aNewFileReplacesTheOldOneAndReportsSkippedRows() throws Exception {
        upload(SampleData.open().readAllBytes());
        upload(excel(
                new String[] {"Id", "Name", "Address", "Point", "Phone"},
                new String[] {"a", "Chợ Mới", "", "10,105", "1900"},
                new String[] {"b", "Chợ Cũ", "", "no point", ""}))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.places").value(1))
                .andExpect(jsonPath("$.added").value(1))
                .andExpect(jsonPath("$.removed").value(108))
                .andExpect(jsonPath("$.skipped").value(1))
                .andExpect(jsonPath("$.skipped_rows[0].row").value(3))
                .andExpect(jsonPath("$.skipped_rows[0].reason", startsWith("Point is not")));

        search("cho").andExpect(jsonPath("$.results", hasSize(1)));
        mvc.perform(get("/api/v1/dataset/places/a")).andExpect(jsonPath("$[0].Phone").value("1900"));
    }

    @Test
    void acceptsCsvAndJsonFilesToo() throws Exception {
        upload("Id,Name,Address,Point,Phone\na,Chợ Mới,\"Số 1, phố Huế\",\"10,105\",1900\n"
                .getBytes(StandardCharsets.UTF_8))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.places").value(1));
        search("cho moi").andExpect(jsonPath("$.results[0].address").value("Số 1, phố Huế"))
                .andExpect(jsonPath("$.results[0].display").value("Chợ Mới, Số 1, phố Huế"));
        mvc.perform(get("/api/v1/dataset/places/a")).andExpect(jsonPath("$[0].Phone").value("1900"));

        upload("""
                [{"Id": "j", "Name": "Chợ Đêm", "Lat": 10.5, "Lng": 105.5, "Phone": 1900}]"""
                .getBytes(StandardCharsets.UTF_8))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.places").value(1));
        search("cho dem").andExpect(jsonPath("$.results[0].ref_id").value("j"));
        mvc.perform(get("/api/v1/dataset/places/j")).andExpect(jsonPath("$[0].Phone").value("1900"));
    }

    @Test
    void theUnitsOfAnAddressAreReadFromTheFile() throws Exception {
        upload("Id,Name,Address,Point\na,Chợ Mới,\"Số 1, Phường 4, Quận 5, TP.HCM\",\"10,105\"\n"
                .getBytes(StandardCharsets.UTF_8));

        search("cho moi").andExpect(jsonPath("$.results[0].address").value("Số 1, Phường 4, Quận 5, TP.HCM"))
                .andExpect(jsonPath("$.results[0].boundaries", hasSize(3)))
                .andExpect(jsonPath("$.results[0].boundaries[0].type").value(2))
                .andExpect(jsonPath("$.results[0].boundaries[0].id").value(656652))
                .andExpect(jsonPath("$.results[0].boundaries[0].name").value("4"))
                .andExpect(jsonPath("$.results[0].boundaries[0].prefix").value("Phường"))
                .andExpect(jsonPath("$.results[0].boundaries[0].full_name").value("Phường 4"));
    }

    @Test
    void anInvalidFileKeepsTheOldPlaces() throws Exception {
        upload(SampleData.open().readAllBytes());
        upload("PK\u0003\u0004 not really a zip".getBytes(StandardCharsets.ISO_8859_1))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_FILE"))
                .andExpect(jsonPath("$.detail", startsWith("The .xlsx file cannot be read")));
        upload(new byte[0])
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("The file is empty"));
        upload(excel(new String[] {"Id", "Name"}))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INVALID_DATA"))
                .andExpect(jsonPath("$.detail").value(MISSING_COLUMNS + "Id, Name"));

        mvc.perform(get("/api/v1/dataset")).andExpect(jsonPath("$.places").value(108));
    }

    @Test
    void explainsAMissingFile() throws Exception {
        mvc.perform(multipart(HttpMethod.PUT, "/api/v1/dataset"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Required part 'file' is not present."));
        mvc.perform(put("/api/v1/dataset").content("x").contentType("text/plain"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.detail").value("Content-Type 'text/plain' is not supported."));
        mvc.perform(post("/api/v1/dataset").content("[]").contentType("application/json"))
                .andExpect(status().isMethodNotAllowed());
    }

    @Test
    void addsUpdatesFindsAndRemovesSinglePlaces() throws Exception {
        json(put("/api/v1/dataset"), """
                [{"Id": "a", "Name": "Chợ Mới", "Point": "10.5,105.5"},
                 {"Id": "b", "Name": "Chợ Cũ", "Lat": 10.25, "Lng": 105, "Phone": 1900}]""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.places").value(2));
        json(post("/api/v1/dataset/places"), """
                [{"Id": "b", "Name": "Chợ Cũ Mới", "Point": "10.5,105.5"}, {"Id": "c", "Name": "Chợ Cá", "Point": "x"},
                 {"Id": "d", "Name": "Chợ Đêm", "Point": "11,106"}]""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.places").value(3))
                .andExpect(jsonPath("$.added").value(1))
                .andExpect(jsonPath("$.replaced").value(1))
                .andExpect(jsonPath("$.skipped_rows[0].row").value(2));
        mvc.perform(multipart("/api/v1/dataset/places").file(new MockMultipartFile("file", "a.csv", null,
                        "Id,Name,Point\ne,Chợ Sáng,\"11,106\"\n".getBytes(StandardCharsets.UTF_8))))
                .andExpect(jsonPath("$.places").value(4));

        mvc.perform(get("/api/v1/dataset/places/b")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].Name").value("Chợ Cũ Mới"));
        mvc.perform(get("/api/v1/dataset/places/zzz")).andExpect(status().isNotFound());
        search("cho cu moi").andExpect(jsonPath("$.results[0].name").value("Chợ Cũ Mới"));

        mvc.perform(delete("/api/v1/dataset/places/a")).andExpect(status().isNoContent());
        mvc.perform(delete("/api/v1/dataset/places/a")).andExpect(status().isNotFound());
        mvc.perform(delete("/api/v1/dataset/places").param("id", "b", "d", "zzz"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.removed").value(2))
                .andExpect(jsonPath("$.places").value(1));
        mvc.perform(get("/api/v1/dataset"))
                .andExpect(jsonPath("$.places").value(1))
                .andExpect(jsonPath("$.updated_at").isString())
                .andExpect(jsonPath("$.max_file_size").value(MAX_UPLOAD));
        search("cho moi").andExpect(jsonPath("$.results", hasSize(0)));
    }

    @Test
    void deletesAllPlacesOnlyWhenConfirmed() throws Exception {
        json(put("/api/v1/dataset"), "[{\"Id\": \"a\", \"Name\": \"Chợ Mới\", \"Point\": \"10.5,105.5\"}]")
                .andExpect(status().isOk());

        mvc.perform(delete("/api/v1/dataset")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DELETIONS_NOT_CONFIRMED"));
        mvc.perform(delete("/api/v1/dataset").param("confirm", "true").header("X-API-Key", "wrong"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/dataset")).andExpect(jsonPath("$.places").value(1));

        mvc.perform(delete("/api/v1/dataset").param("confirm", "true")).andExpect(status().isOk())
                .andExpect(jsonPath("$.removed").value(1))
                .andExpect(jsonPath("$.places").value(0));
        search("cho moi").andExpect(jsonPath("$.results", hasSize(0)))
                .andExpect(jsonPath("$.dataset_error").isEmpty());
    }

    @Test
    void anIdThatAPathCannotHoldIsFoundAsAParameter() throws Exception {
        String id = "a/b;c%d\\e";
        json(post("/api/v1/dataset/places"), "[{\"Id\": \"a/b;c%d\\\\e\", \"Name\": \"Chợ\", \"Point\": \"10,105\"}]")
                .andExpect(status().isOk());

        mvc.perform(get("/api/v1/dataset/places").param("id", id)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].Id").value(id));
        mvc.perform(delete("/api/v1/dataset/places").param("id", id)).andExpect(jsonPath("$.removed").value(1));
        mvc.perform(get("/api/v1/dataset/places").param("id", id)).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/dataset/places")).andExpect(status().isBadRequest());
    }

    @Test
    void anIdWithACommaIsOneId() throws Exception {
        json(post("/api/v1/dataset/places"), "[{\"Id\": \"x,y\", \"Name\": \"Chợ Phẩy\", \"Point\": \"10,105\"}]")
                .andExpect(status().isOk());

        mvc.perform(delete("/api/v1/dataset/places").param("id", "x,y"))
                .andExpect(jsonPath("$.removed").value(1));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{}                                           | 400 | JSON must be an array of objects, in UTF-8",
            "[1, 2]                                       | 400 | JSON must be an array of objects, in UTF-8",
            "[null]                                       | 400 | JSON must be an array of objects, in UTF-8",
            "[{\"Id\": 1},]                                 | 400 | The JSON is not valid at line 1, column 12. It must be an array of objects, in UTF-8",
            "[{\"Id\": \"a\", \"Name\": \"A\", \"Point\": [1]}] | 422 | The value of Point must be text, a number or a boolean",
            "[]                                           | 422 | The columns Id, Name and Point are required (Lat and Lng can be used instead of Point). The columns found are: none",
    })
    void explainsWhatIsWrongWithJson(String body, int status, String detail) throws Exception {
        json(post("/api/v1/dataset/places"), body)
                .andExpect(status().is(status))
                .andExpect(jsonPath("$.detail").value(detail));
    }

    @Test
    void aSyncNeedsAFileOrADatabase() throws Exception {
        mvc.perform(post("/api/v1/dataset/sync"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NO_DATA_SOURCE"));
    }

    @Test
    void changingDataNeedsTheAdminKeyAndReadingDoesNot() throws Exception {
        mvc.perform(delete("/api/v1/dataset/places/none").header("X-API-Key", "wrong"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        mvc.perform(delete("/api/v1/dataset/places/none").header("X-API-Key", ""))
                .andExpect(status().isUnauthorized());
        // "Authorization: Bearer" works as well, which some clients send more easily.
        mvc.perform(delete("/api/v1/dataset/places/none").header("X-API-Key", "")
                        .header("Authorization", "bearer " + AdminKeyHeader.KEY))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/dataset").header("X-API-Key", "")).andExpect(status().isOk());
    }

    /** MockMvc does not read multipart bodies, so this needs the real server. */
    @ParameterizedTest
    @CsvSource({
            "multipart/form-data, 100, 400, The request is not valid multipart/form-data",
            "multipart/form-data; boundary=x, 100, 400, The request is not valid multipart/form-data",
            "multipart/form-data; boundary=x, 110000000, 413, Maximum upload size exceeded",
    })
    void explainsAnUnreadableUpload(String contentType, int size, int status, String detail) throws Exception {
        String start = "--x\r\nContent-Disposition: form-data; name=\"file\"; filename=\"a.xlsx\"\r\n\r\n";
        try (HttpClient client = HttpClient.newHttpClient()) {
            HttpResponse<String> response = client.send(
                    HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/dataset"))
                            .header("Content-Type", contentType)
                            .header("Authorization", "Bearer " + AdminKeyHeader.KEY)
                            .PUT(HttpRequest.BodyPublishers.ofString(start + "a".repeat(size)))
                            .build(),
                    HttpResponse.BodyHandlers.ofString());

            assertThat(response.statusCode()).isEqualTo(status);
            assertThat(response.body()).contains(detail);
        }
    }
}
