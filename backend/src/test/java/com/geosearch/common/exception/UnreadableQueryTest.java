package com.geosearch.common.exception;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;

/** Queries that Tomcat itself refuses, so they need a real server and a client that does not correct them. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class UnreadableQueryTest {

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

    private void assertRefused(String request) throws IOException {
        try (Socket socket = new Socket("localhost", port)) {
            OutputStream out = socket.getOutputStream();
            out.write((request + " HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n")
                    .getBytes(StandardCharsets.US_ASCII));
            String answer = new String(socket.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            assertThat(answer).startsWith("HTTP/1.1 400")
                    .contains("application/problem+json", "\"code\":\"INVALID_REQUEST\"");
        }
    }
}
