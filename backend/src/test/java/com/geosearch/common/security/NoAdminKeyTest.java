package com.geosearch.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.test.web.servlet.MockMvc;

/** As the server starts when nothing is set: data can be changed without a key, but not by pages of other sites. */
@SpringBootTest(properties = "geosearch.api.admin-key=")
@AutoConfigureMockMvc
class NoAdminKeyTest {

    private static final String PLACE = "[{\"Id\": \"open-1\", \"Name\": \"Chợ Phượng\", \"Point\": \"20.9,105.7\"}]";

    @Autowired
    private MockMvc mvc;

    @Test
    void dataCanBeChangedWithoutAKey() throws Exception {
        mvc.perform(post("/api/v1/dataset/places").contentType(MediaType.APPLICATION_JSON).content(PLACE))
                .andExpect(status().isOk());
        mvc.perform(delete("/api/v1/dataset/places/open-1").header(HttpHeaders.ORIGIN, "http://localhost"))
                .andExpect(status().isNoContent());
        mvc.perform(get("/actuator/metrics")).andExpect(status().isOk());
    }

    @Test
    void aPageOfAnotherSiteIsToldWhatToDo() throws Exception {
        mvc.perform(post("/api/v1/dataset/places").header(HttpHeaders.ORIGIN, "https://evil.example")
                        .contentType(MediaType.APPLICATION_JSON).content(PLACE))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"))
                .andExpect(jsonPath("$.detail").value(containsString("GEOSEARCH_ALLOWED_ORIGINS")));
        mvc.perform(get("/api/v1/dataset").header(HttpHeaders.ORIGIN, "https://evil.example"))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {
            // Origin, Sec-Fetch-Site, allowed
            "-,                        -,           true",
            "http://localhost,         -,           true",
            "https://evil.example,     -,           false",
            "http://localhost:5173,    -,           false",
            "'null',                   -,           false",
            "http://localhost:5173,    same-origin, true",
            "https://evil.example,     cross-site,  false",
            "https://other.localhost,  same-site,   false",
            "https://app.example.com,  cross-site,  true",
    })
    void tellsPagesOfOtherSitesApart(String origin, String fetchSite, boolean allowed) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/dataset/sync");
        if (origin != null) {
            request.addHeader(HttpHeaders.ORIGIN, origin);
        }
        if (fetchSite != null) {
            request.addHeader("Sec-Fetch-Site", fetchSite);
        }

        assertThat(SecurityConfig.notFromAnotherSite(List.of("https://app.example.com"))
                .authorize(() -> null, new RequestAuthorizationContext(request))
                .isGranted()).isEqualTo(allowed);
    }
}
