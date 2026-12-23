package com.geosearch.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;

/** A server with and without the web page. Over HTTP, because MockMvc does not follow the forward to index.html. */
class WebPageTest {

    private static final String NO_PAGE = "This server has no web page, only the API at /api/v1";

    @Nested
    @SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
    class ByDefault {

        @LocalServerPort
        private int port;

        @Test
        void servesThePage() throws Exception {
            HttpResponse<String> page = get(port, "/");

            assertThat(page.statusCode()).isEqualTo(200);
            assertThat(page.headers().firstValue("Content-Type")).hasValueSatisfying(
                    type -> assertThat(type).startsWith("text/html"));
        }
    }

    @Nested
    @SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = "GEOSEARCH_WEB_ENABLED=false")
    class TurnedOff {

        @LocalServerPort
        private int port;

        @Test
        void hasNoPageButEverythingElse() throws Exception {
            assertNoPage(port);
            assertThat(get(port, "/nothing").body()).contains("There is no such resource");
            for (String path : new String[] {"/api/v1/info", "/scalar", "/scalar/scalar.js", "/openapi",
                    "/actuator/health"}) {
                assertThat(get(port, path).statusCode()).as(path).isEqualTo(200);
            }
        }
    }

    /** A JAR that was built without frontend/dist. */
    @Nested
    @SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT,
            properties = "spring.web.resources.static-locations=classpath:/not-built/")
    class NotBuilt {

        @LocalServerPort
        private int port;

        @Test
        void saysThatThereIsNoPage() throws Exception {
            assertNoPage(port);
            assertThat(get(port, "/api/v1/info").statusCode()).isEqualTo(200);
        }
    }

    private static void assertNoPage(int port) throws Exception {
        for (String path : new String[] {"/", "/index.html"}) {
            HttpResponse<String> answer = get(port, path);
            assertThat(answer.statusCode()).as(path).isEqualTo(404);
            assertThat(answer.headers().firstValue("Content-Type")).hasValue("application/problem+json");
            assertThat(answer.body()).contains(NO_PAGE, "\"code\":\"NOT_FOUND\"");
        }
        assertThat(get(port, "/assets/index.js").statusCode()).isEqualTo(404);
    }

    private static HttpResponse<String> get(int port, String path) throws IOException, InterruptedException {
        try (HttpClient http = HttpClient.newHttpClient()) {
            return http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).build(),
                    HttpResponse.BodyHandlers.ofString());
        }
    }
}
