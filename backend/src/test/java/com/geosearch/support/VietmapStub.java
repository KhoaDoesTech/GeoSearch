package com.geosearch.support;

import com.geosearch.search.config.SearchProperties;
import com.geosearch.search.model.ScoringWeights;
import com.geosearch.vietmap.client.VietmapClient;
import com.geosearch.vietmap.config.VietmapProperties;
import com.sun.net.httpserver.HttpServer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Local stand-in for VietMap that gives every request the same answer and records its URL. */
public final class VietmapStub implements AutoCloseable {

    private final HttpServer server;
    private final List<URI> requests = new CopyOnWriteArrayList<>();

    public VietmapStub(int status, String body, Duration delay) throws IOException {
        this(status, body, delay, 0);
    }

    /** @param missing bytes that are announced but never sent, as when the connection breaks */
    private VietmapStub(int status, String body, Duration delay, int missing) throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            requests.add(exchange.getRequestURI());
            try {
                Thread.sleep(delay);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
            exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length + missing);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
    }

    public static VietmapStub ok(String body) throws IOException {
        return new VietmapStub(200, body, Duration.ZERO);
    }

    public static VietmapStub breakingOff(String body) throws IOException {
        return new VietmapStub(200, body, Duration.ZERO, 100);
    }

    public VietmapProperties vietmap(String apiKey) {
        return vietmap(apiKey, Duration.ZERO);
    }

    public VietmapProperties vietmap(String apiKey, Duration pauseAfterError) {
        String baseUrl = "http://" + server.getAddress().getHostString() + ":" + server.getAddress().getPort();
        return new VietmapProperties(apiKey, baseUrl, Duration.ofSeconds(1), Duration.ofMinutes(1), pauseAfterError);
    }

    public VietmapClient client(String apiKey) {
        return new VietmapClient(vietmap(apiKey), new SimpleMeterRegistry());
    }

    /** The settings of application.yml. */
    public static SearchProperties searchProperties() {
        return new SearchProperties(new ScoringWeights(0.4, 0.3, 0.5, 0.2, 0.2, 10),
                new SearchProperties.Results(20, 100, 0.25));
    }

    public List<URI> requests() {
        return requests;
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
