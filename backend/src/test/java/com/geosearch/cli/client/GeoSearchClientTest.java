package com.geosearch.cli.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Answers that a real server seldom gives, and other programs at the address. */
class GeoSearchClientTest {

    private static final String CHANGE = "{\"places\":3,\"added\":1,\"replaced\":0,\"removed\":0,\"skipped\":0,"
            + "\"skipped_rows\":[],\"updated_at\":null,\"new_field\":1}";
    private static final String LIMITED = "{\"code\":\"RATE_LIMITED\",\"detail\":\"Too many requests\"}";

    private record Reply(int status, String body, Map<String, String> headers) {
    }

    private final Queue<Reply> replies = new ArrayDeque<>();
    private final List<String> keys = new ArrayList<>();
    private final List<String> notes = new ArrayList<>();
    private HttpServer server;
    private GeoSearchClient client;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            keys.add(exchange.getRequestHeaders().getFirst("X-API-Key"));
            exchange.getRequestBody().readAllBytes();
            Reply reply = replies.remove();
            reply.headers().forEach(exchange.getResponseHeaders()::add);
            byte[] body = reply.body().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(reply.status(), body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        client = new GeoSearchClient("http://localhost:" + server.getAddress().getPort(), "the-key", notes::add);
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void waitsWhenTheServerAsksForIt() {
        reply(429, LIMITED, Map.of("Retry-After", "1"));
        reply(200, CHANGE, Map.of());

        assertThat(client.sync().value().added()).isEqualTo(1);
        assertThat(notes).containsExactly("Too many requests, waiting 1 s as the server asks.");
    }

    @Test
    void doesNotWaitForever() {
        reply(429, LIMITED, Map.of("Retry-After", "3600"));
        assertThatThrownBy(client::sync).hasMessage("Too many requests");

        for (int i = 0; i < 5; i++) {
            reply(429, LIMITED, Map.of("Retry-After", "0"));
        }
        assertThatThrownBy(client::sync).hasMessage("Too many requests");
        assertThat(replies).isEmpty();
    }

    @Test
    void sendsTheKeyOnlyWithChanges() {
        reply(200, "{\"places\":0,\"storage\":\"server\"}", Map.of());
        reply(200, CHANGE, Map.of());

        client.status();
        client.sync();

        assertThat(keys).containsExactly(null, "the-key");
    }

    @Test
    void recognizesOtherServers() {
        for (Reply other : List.of(new Reply(200, "<html>", Map.of()), new Reply(200, "{}", Map.of()),
                new Reply(200, "", Map.of()), new Reply(404, "<html>", Map.of()),
                new Reply(502, "{\"message\":\"no\"}", Map.of()))) {
            replies.add(other);
            assertThatThrownBy(client::status).hasMessageContaining("does not answer like GeoSearch (HTTP "
                    + other.status());
        }
    }

    @Test
    void doesNotFollowARedirectButNamesIt() {
        reply(301, "", Map.of("Location", "https://geosearch.example.com/api/v1/dataset"));

        assertThatThrownBy(client::status).hasMessageContaining("leads to https://geosearch.example.com");
        assertThat(keys).hasSize(1);
    }

    @Test
    void explainsWhatTheServerRefuses() {
        reply(409, "{\"code\":\"DELETIONS_NOT_CONFIRMED\",\"detail\":\"2 places would be deleted\"}", Map.of());
        assertThatThrownBy(client::sync).hasMessageContainingAll("2 places", "--delete-missing");

        reply(409, "{\"code\":\"DATASET_READ_ONLY\",\"detail\":\"The user may not change the table\"}", Map.of());
        assertThatThrownBy(client::sync).hasMessage("The user may not change the table");

        reply(413, "<html>", Map.of());
        assertThatThrownBy(client::sync).hasMessageContaining("proxy")
                .isInstanceOfSatisfying(ServerException.class, e -> assertThat(e.isAboutTheData()).isTrue());
    }

    @Test
    void saysThatNoServerAnswers() {
        server.stop(0);

        assertThatThrownBy(client::status).hasMessageStartingWith("No server answers at http://localhost:");
    }

    private void reply(int status, String body, Map<String, String> headers) {
        replies.add(new Reply(status, body, headers));
    }
}
