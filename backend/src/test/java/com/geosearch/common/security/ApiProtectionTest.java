package com.geosearch.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.geosearch.search.engine.PlaceSearchEngine;
import com.geosearch.support.SampleData;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@SpringBootTest(properties = {
        "geosearch.vietmap.api-key=",
        "geosearch.api.requests-per-minute=3",
        "geosearch.api.changes-per-minute=4",
        "geosearch.api.admin-key=test-key",
        "geosearch.api.allowed-origins=https://app.example.com",
})
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class ApiProtectionTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private PlaceSearchEngine engine;

    @BeforeEach
    void theEngineFindsNothing() {
        when(engine.search(any(), any())).thenReturn(new PlaceSearchEngine.Matches(new double[0], List.of()));
        when(engine.replace(any())).thenReturn(new PlaceSearchEngine.Change(1, 1, 0, 0));
        when(engine.status()).thenReturn(new PlaceSearchEngine.Status(1, null));
    }

    /** Every test is its own client, so that the limits of one do not affect another. */
    private static RequestPostProcessor client(String address) {
        return request -> {
            request.setRemoteAddr(address);
            return request;
        };
    }

    @Test
    void everyResponseHasARequestIdThatIsAlsoLogged(CapturedOutput log) throws Exception {
        mvc.perform(get("/api/v1/autocomplete?text=secret-words").with(client("10.0.0.1")).header("X-Request-Id", "abc-1"))
                .andExpect(header().string("X-Request-Id", "abc-1"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Cache-Control", "no-cache, no-store, max-age=0, must-revalidate"));

        assertThat(log.getOut())
                .containsPattern("\\[abc-1].*GET /api/v1/autocomplete 200 \\d+ms client=10\\.0\\.0\\.1")
                .doesNotContain("secret-words");
    }

    @ParameterizedTest
    @ValueSource(strings = {"two words", "line\nbreak", "x\u00e9", ""})
    void anIdThatCouldBreakTheLogIsReplaced(String sent) throws Exception {
        String id = mvc.perform(get("/api/v1/unknown").with(client("10.0.0.2" + sent.length())).header("X-Request-Id", sent))
                .andReturn().getResponse().getHeader("X-Request-Id");

        assertThat(id).isNotEqualTo(sent).matches("[0-9a-f-]{36}");
    }

    @Test
    void limitsTheRequestsOfOneClient() throws Exception {
        for (int remaining = 2; remaining >= 0; remaining--) {
            mvc.perform(get("/api/v1/autocomplete?text=a").with(client("10.0.0.3")))
                    .andExpect(status().isOk())
                    .andExpect(header().string("X-RateLimit-Limit", "3"))
                    .andExpect(header().string("X-RateLimit-Remaining", Integer.toString(remaining)));
        }

        mvc.perform(get("/api/v1/search?text=a").with(client("10.0.0.3")))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "20"))
                .andExpect(jsonPath("$.detail").value("Too many requests. Try again in 20 seconds."));
        mvc.perform(get("/api/v1/autocomplete?text=a").with(client("10.0.0.4"))).andExpect(status().isOk());
        mvc.perform(get("/actuator/health").with(client("10.0.0.3")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void changingDataNeedsTheKeyAndHasItsOwnLimit() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "a.xlsx", null, SampleData.open().readAllBytes());

        mvc.perform(multipart(HttpMethod.PUT, "/api/v1/dataset").file(file).with(client("10.0.0.5")))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "ApiKey header=\"X-API-Key\""))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.request_id").isString())
                .andExpect(jsonPath("$.detail").value("A valid X-API-Key header with the admin key is required"));
        mvc.perform(multipart(HttpMethod.PUT, "/api/v1/dataset;x=1").file(file).with(client("10.0.0.5")))
                .andExpect(status().isBadRequest());
        mvc.perform(delete("/api/v1/dataset/places/a").header("X-API-Key", "wrong").with(client("10.0.0.5")))
                .andExpect(status().isUnauthorized());
        // Wrong and missing keys count, so that keys cannot be guessed quickly.
        mvc.perform(delete("/api/v1/dataset/places/a").with(client("10.0.0.5")))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("X-RateLimit-Remaining", "1"));
        mvc.perform(put("/api/v1/dataset").contentType("application/json").content("[{\"Id\":\"a\",\"Name\":\"A\",\"Point\":\"1,1\"}]")
                        .header("X-API-Key", "test-key").with(client("10.0.0.5")))
                .andExpect(status().isOk());
        mvc.perform(multipart(HttpMethod.PUT, "/api/v1/dataset").file(file).header("X-API-Key", "test-key")
                        .with(client("10.0.0.5")))
                .andExpect(status().isTooManyRequests());
        // Reading needs no key.
        mvc.perform(get("/api/v1/dataset").with(client("10.0.0.6"))).andExpect(status().isOk());
    }

    @Test
    void theHealthCheckIsOpenAndTheRestOfTheActuatorNeedsTheKey() throws Exception {
        mvc.perform(get("/actuator/health").with(client("10.0.0.9")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components").doesNotExist());
        mvc.perform(get("/actuator/health").header("X-API-Key", "test-key").with(client("10.0.0.9")))
                .andExpect(jsonPath("$.components.dataset.details.places").value(1));
        mvc.perform(get("/actuator/health/liveness").with(client("10.0.0.9"))).andExpect(status().isOk());
        for (String endpoint : new String[] {"/actuator/metrics", "/actuator/prometheus", "/actuator/info"}) {
            mvc.perform(get(endpoint).with(client("10.0.0.9"))).andExpect(status().isUnauthorized());
        }
        mvc.perform(get("/actuator/metrics").header("X-API-Key", "test-key").with(client("10.0.0.9")))
                .andExpect(status().isOk());
    }

    @Test
    void aKeyCannotBeGuessedThroughTheActuatorEither() throws Exception {
        for (String endpoint : new String[] {"/actuator/metrics", "/actuator/health", "/actuator/metrics"}) {
            mvc.perform(get(endpoint).header("X-API-Key", "guess").with(client("10.0.0.11")));
        }
        mvc.perform(get("/actuator/health").header("Authorization", "Bearer guess").with(client("10.0.0.11")))
                .andExpect(status().isTooManyRequests());
        mvc.perform(get("/actuator/health").with(client("10.0.0.11"))).andExpect(status().isOk());
    }

    @Test
    void theTraceIdOfTheCallerIsTheRequestId() throws Exception {
        mvc.perform(get("/api/v1/dataset").with(client("10.0.0.10"))
                        .header("traceparent", "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01"))
                .andExpect(header().string("X-Request-Id", "4bf92f3577b34da6a3ce929d0e0e4736"));
    }

    @Test
    void anUnexpectedErrorTellsTheClientNothingAndIsLogged(CapturedOutput log) throws Exception {
        when(engine.status()).thenThrow(new IllegalStateException("internal detail"));

        mvc.perform(get("/api/v1/dataset").with(client("10.0.0.7")))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.detail")
                        .value("Unexpected server error. Report the X-Request-Id of this response."));

        assertThat(log.getOut()).contains("Unexpected error", "internal detail");
    }

    @Test
    void onlyConfiguredOriginsMayCallFromABrowser() throws Exception {
        for (int i = 0; i < 5; i++) {
            mvc.perform(options("/api/v1/autocomplete").with(client("10.0.0.8"))
                            .header("Origin", "https://app.example.com")
                            .header("Access-Control-Request-Method", "GET"))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Access-Control-Allow-Origin", "https://app.example.com"));
        }
        mvc.perform(get("/api/v1/autocomplete?text=a").with(client("10.0.0.8"))
                        .header("Origin", "https://other.example.com"))
                .andExpect(status().isForbidden());
    }

    @Test
    void theBucketFillsAgainOverTime() {
        AtomicLong now = new AtomicLong();
        RateLimiter limiter = new RateLimiter(2, now::get);

        assertThat(limiter.acquire("a").allowed()).isTrue();
        assertThat(limiter.acquire("a").allowed()).isTrue();
        assertThat(limiter.acquire("a")).isEqualTo(new RateLimiter.Decision(false, 0, 30));
        now.addAndGet(29_000_000_000L);
        assertThat(limiter.acquire("a")).isEqualTo(new RateLimiter.Decision(false, 0, 1));
        now.addAndGet(1_000_000_000L);
        assertThat(limiter.acquire("a").allowed()).isTrue();
        now.addAndGet(600_000_000_000L);
        assertThat(limiter.acquire("a").remaining()).as("never more than a full bucket").isEqualTo(1);
    }
}
