package com.geosearch.vietmap.client;

import com.geosearch.common.util.TextNormalizer;
import com.geosearch.place.model.GeoPoint;
import com.geosearch.place.model.PlaceInfo;
import com.geosearch.vietmap.config.VietmapProperties;
import com.github.benmanes.caffeine.cache.AsyncCache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.io.IOException;
import java.net.http.HttpClient;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;

/**
 * Uses Autocomplete v4 because Geocode expects a full address and can return nothing for partial text.
 *
 * @see <a href="https://maps.vietmap.vn/docs/map-api/autocomplete-version/autocomplete-v4/">VietMap docs</a>
 */
@Component
public class VietmapClient {

    private static final Logger log = LoggerFactory.getLogger(VietmapClient.class);
    /** Clients see this. How to fix it is only logged, because it names the configuration of the server. */
    private static final String MISSING_KEY = "VietMap is not configured on the server.";
    private static final String UNREACHABLE = "Cannot reach VietMap.";
    /** The key is wrong or blocked, or the quota is used up. Any other 4xx is about one search only. */
    private static final Set<Integer> ACCOUNT_ERRORS = Set.of(401, 403, 423, 429);
    private static final int MIN_TEXT_LENGTH = 2;
    private static final int MAX_CACHED_SEARCHES = 1_000;

    /** Four decimals are 11 m. A location that moves by less would be another search every time. */
    private static final double FOCUS_PRECISION = 10_000;

    private final RestClient http;
    private final String apiKey;
    private final long pauseNanos;
    private final long timeoutNanos;
    /** The last failure that every search would run into, null when there is none. */
    private final AtomicReference<Outage> outage = new AtomicReference<>();
    private volatile long lastAnswer;
    /** Whether a search has failed since then. */
    private final AtomicBoolean hasFailed = new AtomicBoolean();
    private final AsyncCache<Search, Response> cache;
    private final MeterRegistry metrics;

    private record Search(String text, GeoPoint focus, Map<String, String> filters) {
    }

    private record Outage(Response response, long time) {
    }

    /** @param error why there are no places, null when the call succeeded */
    public record Response(List<PlaceInfo> places, String error) {

        private static Response failed(String error) {
            return new Response(List.of(), error);
        }
    }

    public VietmapClient(VietmapProperties config, MeterRegistry metrics) {
        this.metrics = metrics;
        apiKey = config.apiKey().strip();
        pauseNanos = config.pauseAfterError().toNanos();
        timeoutNanos = config.timeout().toNanos();
        lastAnswer = System.nanoTime() - timeoutNanos;
        if (!config.enabled()) {
            log.warn("VietMap API key is missing, only your own places can be found. Set VIETMAP_API_KEY in "
                    + ".env or in the environment and restart.");
        }
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(config.timeout()).build());
        requestFactory.setReadTimeout(config.timeout());
        http = RestClient.builder().baseUrl(config.baseUrl()).requestFactory(requestFactory).build();
        cache = Caffeine.newBuilder()
                .maximumSize(MAX_CACHED_SEARCHES)
                .expireAfterWrite(config.cacheTime())
                .executor(Executors.newVirtualThreadPerTaskExecutor())
                .buildAsync();
    }

    /**
     * Sends the text as it was typed, so that VietMap answers as it does without GeoSearch. Runs in the background and
     * never fails, so a VietMap failure cannot break the results of the dataset. The same search is sent to VietMap only
     * once, also while the first one is still running, because every call uses up quota. After an outage VietMap is left
     * alone for a moment, and searches get the same error without waiting. Then one search tries it again.
     *
     * @param focus null when unknown
     * @param filters further parameters of Autocomplete v4, by their VietMap name
     */
    public CompletableFuture<Response> search(String query, GeoPoint focus, Map<String, String> filters) {
        if (TextNormalizer.words(query).isEmpty() || query.strip().length() < MIN_TEXT_LENGTH) {
            return CompletableFuture.completedFuture(new Response(List.of(), null));
        }
        if (apiKey.isEmpty()) {
            return CompletableFuture.completedFuture(Response.failed(MISSING_KEY));
        }
        Search search = new Search(TextNormalizer.normalize(query), rounded(focus), filters);
        CompletableFuture<Response> known = cache.getIfPresent(search);
        Outage last = outage.get();
        if (known == null && last != null && isPaused(last)) {
            return CompletableFuture.completedFuture(last.response);
        }
        CompletableFuture<Response> call = cache.get(search, this::request);
        return call.thenApply(response -> {
            if (response.error() != null) {
                // Only this call, not a newer one of the same search.
                cache.asMap().remove(search, call);
            }
            return response;
        });
    }

    private boolean isPaused(Outage last) {
        long now = System.nanoTime();
        return now - last.time < pauseNanos || !outage.compareAndSet(last, new Outage(last.response, now));
    }

    private static GeoPoint rounded(GeoPoint focus) {
        return focus == null ? null : new GeoPoint(
                Math.round(focus.lat() * FOCUS_PRECISION) / FOCUS_PRECISION,
                Math.round(focus.lng() * FOCUS_PRECISION) / FOCUS_PRECISION);
    }

    private Response request(Search search) {
        Timer.Sample time = Timer.start(metrics);
        Response response = call(search);
        time.stop(Timer.builder("geosearch.vietmap")
                .description("Calls of VietMap Autocomplete")
                .tag("outcome", response.error() == null ? "success" : "error")
                .register(metrics));
        if (response.error() == null) {
            endOutage();
        } else {
            log.warn(response.error());
        }
        return response;
    }

    private Response call(Search search) {
        // The exceptions are not logged because their message contains the URL with the API key.
        try {
            JsonNode[] places = send(search);
            return places == null
                    ? Response.failed("VietMap returned an empty response.")
                    : new Response(VietmapPlaceReader.read(List.of(places), search.focus() != null), null);
        } catch (RestClientResponseException e) {
            int status = e.getStatusCode().value();
            Response failed = Response.failed(describe(status));
            if (ACCOUNT_ERRORS.contains(status)) {
                return startPause(failed);
            }
            if (e.getStatusCode().is5xxServerError()) {
                return pauseUnlessOthersWork(failed);
            }
            endOutage();
            return failed;
        } catch (ResourceAccessException e) {
            return pauseUnlessOthersWork(Response.failed(UNREACHABLE));
        } catch (RestClientException e) {
            // The connection can also break, or time out, while the body is read.
            if (e.contains(IOException.class)) {
                return pauseUnlessOthersWork(Response.failed(UNREACHABLE));
            }
            return Response.failed("VietMap returned an unexpected response format.");
        } catch (RuntimeException e) {
            // A search must still return the places of the dataset, whatever went wrong here.
            log.error("Unexpected error while calling VietMap: {}", e.getClass().getName());
            return Response.failed("VietMap could not be asked.");
        }
    }

    private void endOutage() {
        lastAnswer = System.nanoTime();
        hasFailed.set(false);
        outage.set(null);
    }

    /** One slow or failed answer is no outage, nor are more of them while VietMap answers other searches. */
    private Response pauseUnlessOthersWork(Response response) {
        boolean isFirst = !hasFailed.getAndSet(true);
        return isFirst || System.nanoTime() - lastAnswer < timeoutNanos ? response : startPause(response);
    }

    private Response startPause(Response response) {
        outage.set(new Outage(response, System.nanoTime()));
        return response;
    }

    private JsonNode[] send(Search search) {
        Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("apikey", apiKey);
        parameters.put("text", search.text());
        if (search.focus() != null) {
            parameters.put("focus", search.focus().toString());
        }
        parameters.putAll(search.filters());
        return http.get()
                .uri(uri -> {
                    uri.path("/api/autocomplete/v4");
                    // Values are passed as variables, so that they are encoded and cannot add parameters.
                    parameters.keySet().forEach(name -> uri.queryParam(name, "{" + name + "}"));
                    return uri.build(parameters);
                })
                .retrieve()
                .body(JsonNode[].class);
    }

    private static String describe(int status) {
        return switch (status) {
            case 401 -> "VietMap rejected the API key of the server.";
            case 423 -> "VietMap blocked the request. The quota is used up or the API is not enabled for this key.";
            case 429 -> "Too many requests to VietMap. Try again in a few minutes.";
            default -> "VietMap returned HTTP " + status + ".";
        };
    }
}
