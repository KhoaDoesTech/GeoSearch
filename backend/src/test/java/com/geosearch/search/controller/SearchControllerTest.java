package com.geosearch.search.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.lessThan;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.geosearch.common.config.WebConfig;
import com.geosearch.search.config.SearchProperties;
import com.geosearch.search.engine.PlaceSearchEngine;
import com.geosearch.search.service.SearchQueryFactory;
import com.geosearch.search.service.SearchService;
import com.geosearch.support.SampleData;
import com.geosearch.support.VietmapStub;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.accept.ApiVersionStrategy;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.ApiVersionConfigurer;

@SpringBootTest(properties = "geosearch.vietmap.api-key=")
@AutoConfigureMockMvc
class SearchControllerTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private PlaceSearchEngine engine;

    @BeforeAll
    static void loadSampleData(@Autowired PlaceSearchEngine engine) throws IOException {
        engine.replace(SampleData.load().places());
    }

    @ParameterizedTest
    @ValueSource(strings = {"tphcm", "HCM", "tp. hcm", "le quang dinh tp hcm"})
    void findsPlacesByTheShortNamesOfCities(String text) throws Exception {
        mvc.perform(get("/api/v1/autocomplete").param("text", text))
                .andExpect(jsonPath("$.results[0].address", containsString("Hồ Chí Minh")));
    }

    @ParameterizedTest
    @CsvSource({"/api/v1/search", "/api/v1/autocomplete"})
    void bothApisReturnTheSamePlaces(String path) throws Exception {
        mvc.perform(get(path).param("text", "CHỢ PHƯỢNG").param("focus", "20.90,105.76"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.query").value("CHỢ PHƯỢNG"))
                .andExpect(jsonPath("$.results[0].source").value("dataset"))
                .andExpect(jsonPath("$.results[0].name").value("Nhà Thuốc Hoa Mai Chợ Phượng Vĩ"))
                .andExpect(jsonPath("$.results[0].point").value("20.9012,105.7634"))
                .andExpect(jsonPath("$.results[0].display").value("Nhà Thuốc Hoa Mai Chợ Phượng Vĩ"))
                .andExpect(jsonPath("$.results[0].address").value(""))
                .andExpect(jsonPath("$.results[0].distance").value(lessThan(2.0)))
                .andExpect(jsonPath("$.results[0].ref_id").value(nullValue()))
                .andExpect(jsonPath("$.results[0].boundaries", hasSize(0)))
                .andExpect(jsonPath("$.results[0].categories", hasSize(0)))
                .andExpect(jsonPath("$.results[0].entry_points", hasSize(0)))
                .andExpect(jsonPath("$.results[0].data_old").value(nullValue()))
                .andExpect(jsonPath("$.results[0].data_new").value(nullValue()))
                .andExpect(jsonPath("$.results[0].id").value("HM-001"))
                .andExpect(jsonPath("$.results[0].payload.Id").value("HM-001"))
                .andExpect(jsonPath("$.results[0].payload.Point").value(containsString("20.9012")))
                .andExpect(jsonPath("$.results[0].info").doesNotExist())
                .andExpect(jsonPath("$.vietmap_error").value("VietMap is not configured on the server."))
                .andExpect(jsonPath("$.dataset_error").isEmpty());
    }

    @Test
    void onlySearchExplainsTheRanking() throws Exception {
        mvc.perform(get("/api/v1/search").param("text", "cho phuong vi"))
                .andExpect(jsonPath("$.results[0].score").value(1.0))
                .andExpect(jsonPath("$.results[0].match").value("exact"))
                .andExpect(jsonPath("$.results[0].signals.text").value(1.0))
                .andExpect(jsonPath("$.weights.distance").value(0.5));
        mvc.perform(get("/api/v1/autocomplete").param("text", "cho phuong vi"))
                .andExpect(jsonPath("$.results[0].score").doesNotExist())
                .andExpect(jsonPath("$.results[0].match").doesNotExist())
                .andExpect(jsonPath("$.results[0].signals").doesNotExist())
                .andExpect(jsonPath("$.weights").doesNotExist());
    }

    /** The versioning of the application, for a controller that is set up without it. */
    private static ApiVersionStrategy apiVersions() {
        class Configurer extends ApiVersionConfigurer {
            ApiVersionStrategy strategy() {
                new WebConfig(false).configureApiVersioning(this);
                return getApiVersionStrategy();
            }
        }
        return new Configurer().strategy();
    }

    @Test
    void sendsTheVietmapParametersUnderTheirOwnNames() throws Exception {
        try (VietmapStub stub = VietmapStub.ok("[]")) {
            SearchProperties properties = VietmapStub.searchProperties();
            SearchService service = new SearchService(engine, stub.client("test-key"), SampleData.DIRECTORY);

            List<HandlerMethodArgumentResolver> resolvers = new ArrayList<>();
            new WebConfig(false).addArgumentResolvers(resolvers);

            MockMvcBuilders.standaloneSetup(new SearchController(
                            service, new SearchQueryFactory(properties, SampleData.DIRECTORY), properties))
                    .setApiVersionStrategy(apiVersions())
                    .setCustomArgumentResolvers(resolvers.toArray(HandlerMethodArgumentResolver[]::new))
                    .build()
                    .perform(get("/api/v1/autocomplete")
                            .param("text", "Chợ & Phượng")
                            .param("focus", "10.5,106.25")
                            .param("display_type", "5")
                            .param("cityId", "12")
                            .param("distId", "1292")
                            .param("wardId", "984332")
                            .param("circle_center", "(10.5,106.25)")
                            .param("circle_radius", "200")
                            .param("cats", "1002-1")
                            .param("layers", "poi", "address")
                            .param("admin_new", "false")
                            .param("apikey", "not-this-one")
                            .param("priority", "vietmap"))
                    .andExpect(status().isOk());

            assertThat(stub.requests()).singleElement().satisfies(uri ->
                    assertThat(uri.getRawQuery().split("&")).containsExactlyInAnyOrder(
                            "apikey=test-key", "text=Ch%E1%BB%A3%20%26%20Ph%C6%B0%E1%BB%A3ng", "display_type=5", "focus=10.5%2C106.25",
                            "cityId=12", "distId=1292", "wardId=984332", "circle_center=10.5%2C106.25",
                            "circle_radius=200", "cats=1002-1", "layers=POI%2CADDRESS", "admin_new=false"));
        }
    }

    @Test
    void onlyTheSearchApiAcceptsOtherWeights() throws Exception {
        MockHttpServletRequestBuilder request =
                get("/api/v1/search").param("text", "cho phuong").param("focus", "10.03,105.77");

        mvc.perform(request)
                .andExpect(jsonPath("$.results[0].distance").value(greaterThan(1000.0)))
                .andExpect(jsonPath("$.results[0].score").value(lessThan(0.7)));
        mvc.perform(request.param("distance_weight", "0").param("half_distance_km", "50"))
                .andExpect(jsonPath("$.results[0].score").value(1.0))
                .andExpect(jsonPath("$.weights.distance").value(0.0))
                .andExpect(jsonPath("$.weights.half_distance_km").value(50.0));
        // Weights mean nothing to the API for applications, so even a wrong one is not an error there.
        mvc.perform(get("/api/v1/autocomplete").param("text", "cho phuong").param("text_weight", "abc"))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "text_weight=x        | text_weight must be a number above 0 and at most 1000",
            "text_weight=0        | text_weight must be a number above 0 and at most 1000",
            "text_weight=0x1p3    | text_weight must be a number above 0 and at most 1000",
            "phrase_weight=1001   | phrase_weight must be a number from 0 to 1000",
            "phrase_weight=-1     | phrase_weight must be a number from 0 to 1000",
            "region_weight=NaN    | region_weight must be a number from 0 to 1000",
            "half_distance_km=0   | half_distance_km must be a number above 0 and at most 100000",
    })
    void explainsInvalidWeights(String weight, String detail) throws Exception {
        mvc.perform(get("/api/v1/search?text=a&" + weight))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(detail))
                .andExpect(jsonPath("$.parameter").value(weight.substring(0, weight.indexOf('='))));
    }

    @Test
    void blankParametersCountAsNotSent() throws Exception {
        mvc.perform(get("/api/v1/search?text=+&focus=&limit=&priority=&priority_mode=&text_weight=&sources="
                        + "&circle_center=&circle_radius=&layers=&display_type=&cityId="))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results", hasSize(0)));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "''                           | Required parameter 'text' is not present.",
            "q=a                          | Required parameter 'text' is not present.",
            "text=a&limit=0               | limit must be a whole number from 1 to 100",
            "text=a&limit=abc             | limit must be a whole number from 1 to 100",
            "text=a&limit=101             | limit must be a whole number from 1 to 100",
            "text=a&circle_center=10,105  | circle_center needs circle_radius",
            "text=a&focus=10              | focus must be \"lat,lng\", for example 10.03,105.77",
            "text=a&focus=91,105          | focus must be \"lat,lng\", for example 10.03,105.77",
            "text=a&circle_center=x       | circle_center must be \"lat,lng\", for example 10.03,105.77",
            "text=a&circle_radius=100     | circle_radius needs circle_center",
            "text=a&display_type=4        | display_type must be one of 1, 2, 3, 5, 6",
            "text=a&cityId=-1             | cityId must be a whole number greater than 0",
            "text=a&layers=HOUSE          | layers must be a comma separated list of POI, ADDRESS, VILLAGE, WARD, DIST, CITY, STREET",
            "text=a&admin_new=yes         | admin_new must be one of true, false",
            "text=a&priority=other        | priority must be dataset or vietmap",
            "text=a&distId=x              | distId must be a whole number greater than 0",
            "text=a&sources=google        | sources must be dataset, vietmap or dataset,vietmap",
            "text=a&sources=dataset,      | sources must be dataset, vietmap or dataset,vietmap",
            "text=a&priority_mode=first    | priority_mode must be top or tie",
            "text=a&cats=1%26x            | cats must be category codes separated by commas, for example 1002-1",
    })
    void explainsInvalidParameters(String query, String detail) throws Exception {
        for (String path : new String[] {"/api/v1/search", "/api/v1/autocomplete"}) {
            mvc.perform(get(path + "?" + query))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.status").value(400))
                    .andExpect(jsonPath("$.detail").value(detail));
        }
    }

    @Test
    void explainsWrongPathsAndMethods() throws Exception {
        mvc.perform(get("/api/unknown")).andExpect(status().isNotFound()).andExpect(jsonPath("$.status").value(404));
        mvc.perform(post("/api/v1/autocomplete?text=a").header("X-API-Key", "test-key"))
                .andExpect(status().isMethodNotAllowed());
    }

    @Test
    void theLimitCanBeChosenAndTheTotalTellsWhatIsMissing() throws Exception {
        mvc.perform(get("/api/v1/autocomplete?text=nha thuoc"))
                .andExpect(jsonPath("$.results", hasSize(20)))
                .andExpect(jsonPath("$.total.dataset").value(greaterThan(90)))
                .andExpect(jsonPath("$.total.vietmap").value(0));
        mvc.perform(get("/api/v1/autocomplete?text=nha thuoc&limit=100")).andExpect(jsonPath("$.results", hasSize(100)));
        mvc.perform(get("/api/v1/autocomplete?text=nha thuoc&limit=1")).andExpect(jsonPath("$.results", hasSize(1)));
    }

    @Test
    void acceptsTheLongestTextAndRejectsALongerOne() throws Exception {
        mvc.perform(get("/api/v1/search").param("text", "a".repeat(200))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/search").param("text", "a".repeat(201)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("text must be at most 200 characters"));
    }
}
