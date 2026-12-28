package com.geosearch.common.exception;

import static org.assertj.core.api.Assertions.assertThat;

import com.geosearch.support.AdminKeyHeader;
import java.io.IOException;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;

/** What Tomcat or the firewall refuses, so it needs a real server and a client that does not correct it. */
@SpringBootTest(properties = "server.tomcat.connection-timeout=500ms", webEnvironment = WebEnvironment.RANDOM_PORT)
class RefusedRequestTest {

    @LocalServerPort
    private int port;

    @ParameterizedTest
    @ValueSource(strings = {"text=%ZZ", "text=%", "text=ch%E1%BB"})
    void aWrongEncodingIsAnErrorOfTheClient(String query) throws Exception {
        assertRefused("GET /api/v1/autocomplete?" + query);
    }

    @ParameterizedTest
    @ValueSource(ints = {1_001, 1_500})
    void tooManyParametersAreAnErrorOfTheClient(int count) throws Exception {
        assertRefused("GET /api/v1/autocomplete?" + "id=a&".repeat(count));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/v1//autocomplete", "/api/v1/autocomplete;x=1", "/api/v1/dataset/places/a%3Bb"})
    void aPathThatTheFirewallRefusesIsAnErrorOfTheClient(String path) throws Exception {
        assertRefused("GET " + path);
    }

    @Test
    void theAddressOfErrorsIsNoPage() throws Exception {
        assertThat(answer("GET /error")).startsWith("HTTP/1.1 404")
                .contains("application/problem+json", "\"code\":\"NOT_FOUND\"", "\"request_id\":\"");
        assertThat(answer("TRACE /api/v1/info")).startsWith("HTTP/1.1 405").contains("\"code\":\"METHOD_NOT_ALLOWED\"");
    }

    @ParameterizedTest
    @ValueSource(strings = {"application/json", "multipart/form-data; boundary=x"})
    void anUploadThatStopsOnTheWayCanBeSentAgain(String type) throws Exception {
        assertThat(answer("POST /api/v1/dataset/places", "Content-Type: " + type, "Content-Length: 100",
                "X-API-Key: " + AdminKeyHeader.KEY)).startsWith("HTTP/1.1 408")
                .contains("\"code\":\"INVALID_REQUEST\"", "Send it again");
    }

    private void assertRefused(String request) throws IOException {
        assertThat(answer(request)).startsWith("HTTP/1.1 400")
                .contains("application/problem+json", "\"code\":\"INVALID_REQUEST\"", "\"request_id\":\"");
    }

    private String answer(String request, String... headers) throws IOException {
        try (Socket socket = new Socket("localhost", port)) {
            OutputStream out = socket.getOutputStream();
            String more = Stream.of(headers).map(header -> header + "\r\n").collect(Collectors.joining());
            out.write((request + " HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n" + more + "\r\n")
                    .getBytes(StandardCharsets.US_ASCII));
            return new String(socket.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
