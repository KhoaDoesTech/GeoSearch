package com.geosearch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** What every client relies on: versions, the shape of errors, the health check and the description of the API. */
@SpringBootTest(properties = "geosearch.vietmap.api-key=")
@AutoConfigureMockMvc
class ApiContractTest {

    @Autowired
    private MockMvc mvc;

    @ParameterizedTest
    @CsvSource({
            "/api/v2/autocomplete?text=a,             400, UNSUPPORTED_API_VERSION",
            "/api/vx/autocomplete?text=a,             400, UNSUPPORTED_API_VERSION",
            "/api/v1/nothing,                         404, NOT_FOUND",
            "/api/autocomplete?text=a,                404, NOT_FOUND",
            "/nothing,                                404, NOT_FOUND",
            "/api/v1/autocomplete,                    400, INVALID_PARAMETER",
            "/api/v1/dataset/places,                  400, INVALID_PARAMETER",
    })
    void everyErrorIsAProblemWithACode(String path, int status, String code) throws Exception {
        mvc.perform(get(path))
                .andExpect(status().is(status))
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.title").isString())
                .andExpect(jsonPath("$.request_id").isString());
    }

    @Test
    void aWrongMethodAndContentTypeHaveTheirOwnCodes() throws Exception {
        // Without the key every request that could change something is refused first.
        mvc.perform(post("/api/v1/autocomplete")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/autocomplete").header("X-API-Key", "test-key"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
        mvc.perform(post("/api/v1/dataset/places").header("X-API-Key", "test-key")
                        .contentType(MediaType.TEXT_PLAIN).content("x"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
        mvc.perform(get("/api/v1/autocomplete?text=a").accept(MediaType.APPLICATION_XML))
                .andExpect(status().isNotAcceptable());
    }

    @Test
    void aWrongParameterIsNamed() throws Exception {
        mvc.perform(get("/api/v1/search?text=a&priority_mode=x"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.parameter").value("priority_mode"))
                .andExpect(jsonPath("$.detail").value("priority_mode must be top or tie"));
    }

    @Test
    void theHealthCheckHasProbes() throws Exception {
        for (String path : new String[] {"/actuator/health", "/actuator/health/liveness",
                "/actuator/health/readiness"}) {
            mvc.perform(get(path)).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
        }
        mvc.perform(get("/actuator/env")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/env").header("X-API-Key", "test-key")).andExpect(status().isNotFound());
    }

    @Test
    void theApiIsDescribedWithTheNamesOfItsUrls() throws Exception {
        String search = "$.paths['/api/v1/search'].get.parameters[*].name";
        mvc.perform(get("/openapi"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths.keys()").value(hasItems("/api/v1/autocomplete", "/api/v1/search/weights",
                        "/api/v1/dataset", "/api/v1/dataset/places", "/api/v1/dataset/places/{id}")))
                .andExpect(jsonPath(search).value(hasItems("text", "display_type", "priority_mode", "circle_center",
                        "cityId", "text_weight", "half_distance_km")))
                .andExpect(jsonPath("$.paths['/api/v1/dataset/places'].delete.parameters[*].name")
                        .value(containsInAnyOrder("id")))
                .andExpect(jsonPath("$.paths['/api/v1/dataset/places'].delete.security[0].adminKey").exists())
                .andExpect(jsonPath("$.components.schemas.Problem.properties.code.enum")
                        .value(hasItem("UNSUPPORTED_API_VERSION")))
                .andExpect(jsonPath("$.info.description").value(startsWith("Hybrid autocomplete")))
                // The same behind every proxy, and in the openapi.json of a release.
                .andExpect(jsonPath("$.servers[*].url").value(contains("/")))
                // The names of the responses, as the API sends them.
                .andExpect(jsonPath("$.components.schemas.Place.properties.ref_id").exists())
                .andExpect(jsonPath("$.components.schemas.Place.properties.data_old").exists())
                .andExpect(jsonPath("$.components.schemas.Boundary.properties.full_name").exists())
                // Flat in the description, as in the responses.
                .andExpect(jsonPath("$.components.schemas.ScoredPlace.properties.ref_id").exists())
                .andExpect(jsonPath("$.components.schemas.ScoredPlace.properties.score").exists())
                .andExpect(jsonPath("$.components.schemas.DatasetStatus.properties.max_file_size").exists());
        mvc.perform(get("/scalar")).andExpect(status().isOk());
    }

    @ParameterizedTest
    @CsvSource({
            "/api/v1/autocomplete, AutocompleteResponse, Place",
            "/api/v1/search,       SearchResponse,       ScoredPlace",
    })
    void theExamplesHaveTheFieldsOfTheirSchemas(String path, String answer, String place) throws Exception {
        String api = mvc.perform(get("/openapi")).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String response = "$.paths['" + path + "'].get.responses['200'].content['application/json']";
        Map<String, Object> example = JsonPath.read(api, response + ".examples['The first three of both sources'].value");

        assertThat(JsonPath.<String>read(api, response + ".schema.$ref")).endsWith("/" + answer);
        assertThat(example.keySet()).containsExactlyInAnyOrderElementsOf(required(api, answer));
        assertThat(JsonPath.<List<Map<String, Object>>>read(example, "$.results"))
                .allSatisfy(result ->
                        assertThat(result.keySet()).containsExactlyInAnyOrderElementsOf(required(api, place)))
                .extracting(result -> result.get("source")).contains("dataset", "vietmap");
    }

    /** Scalar sends every parameter that has an example, so a filter with one would hide results from the start. */
    @ParameterizedTest
    @ValueSource(strings = {"/api/v1/autocomplete", "/api/v1/search"})
    void theFirstRequestOfAReaderHasNoFilter(String path) throws Exception {
        mvc.perform(get("/openapi")).andExpect(
                jsonPath("$.paths['" + path + "'].get.parameters[?(@.example)].name")
                        .value(containsInAnyOrder("text", "focus", "sources")));
    }

    /** What a reader sees at /scalar. */
    @Test
    void everythingIsDescribed() throws Exception {
        String api = mvc.perform(get("/openapi")).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        Map<String, Map<String, Map<String, Object>>> paths = JsonPath.read(api, "$.paths");
        Map<String, Map<String, Object>> schemas = JsonPath.read(api, "$.components.schemas");

        assertThat(paths.keySet()).first().isEqualTo("/api/v1/autocomplete");
        assertThat(JsonPath.<List<String>>read(api, "$.tags[*].name")).containsExactly("Search", "Dataset", "Info");
        assertThat(paths.values()).flatExtracting(Map::values).allSatisfy(operation -> {
            assertThat(operation).containsKeys("summary", "description");
            assertThat(JsonPath.<List<String>>read(operation, "$.responses[*].description")).doesNotContain("OK");
        });
        assertThat(JsonPath.<List<String>>read(api, "$.paths..parameters[?(!@.description)].name")).isEmpty();
        schemas.forEach((name, schema) -> {
            assertThat(schema).as(name).containsKey("description");
            JsonPath.<Map<String, Map<String, Object>>>read(schema, "$.properties").forEach((field, type) ->
                    assertThat(type.keySet()).as(name + "." + field).containsAnyOf("description", "$ref"));
        });
    }

    private static List<String> required(String api, String schema) {
        return JsonPath.read(api, "$.components.schemas." + schema + ".required");
    }

    /** For generated clients, which only know what the description says. */
    @Test
    void theDescriptionIsCompleteEnoughToGenerateAClient() throws Exception {
        String upsert = "$.paths['/api/v1/dataset/places'].post";
        String place = "$.components.schemas.Place";
        mvc.perform(get("/openapi"))
                .andExpect(jsonPath("$.paths['/api/v1/autocomplete'].get.responses['200'].content.keys()")
                        .value(contains("application/json")))
                .andExpect(jsonPath("$.paths[*][*].operationId", hasSize(13)))
                // A file and a JSON array are two ways to send the same.
                .andExpect(jsonPath(upsert + ".requestBody.content.keys()")
                        .value(containsInAnyOrder("application/json", "multipart/form-data")))
                .andExpect(jsonPath(upsert + ".requestBody.content['application/json'].schema.items.example.Id")
                        .value("HM-00001"))
                .andExpect(jsonPath(upsert + ".responses.keys()").value(containsInAnyOrder(
                        "200", "400", "401", "403", "409", "413", "415", "422", "429", "502", "default")))
                .andExpect(jsonPath("$.paths['/api/v1/dataset/places/{id}'].get.responses['404']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/dataset/places'].get.responses['404']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/dataset'].delete.responses['409'].content[*].example.code")
                        .value("DELETIONS_NOT_CONFIRMED"))
                .andExpect(jsonPath("$.paths[*][*].responses['400'].content[*].example.parameter")
                        .value(containsInAnyOrder("text", "text", "id", "id", "confirm")))
                .andExpect(jsonPath("$.paths['/api/v1/search'].get.parameters[?(@.name == 'limit')].schema.maximum")
                        .value(100))
                .andExpect(jsonPath(place + ".required", hasSize(12)))
                .andExpect(jsonPath(place + ".properties.point.type").value(containsInAnyOrder("string", "null")))
                .andExpect(jsonPath(place + ".properties.data_old.anyOf[1].type").value("null"))
                .andExpect(jsonPath("$.components.schemas.Problem.required").value(containsInAnyOrder(
                        "title", "status", "detail", "code", "request_id")));
    }
}
