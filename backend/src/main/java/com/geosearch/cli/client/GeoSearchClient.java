package com.geosearch.cli.client;

import com.geosearch.cli.support.CommandFailedException;
import com.geosearch.cli.support.Program;
import com.geosearch.dataset.dto.DatasetChangeResponse;
import com.geosearch.dataset.dto.DatasetStatusResponse;
import com.geosearch.info.dto.InfoResponse;
import java.io.IOException;
import java.net.ConnectException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublisher;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import javax.net.ssl.SSLException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.json.JsonMapper;

/** Calls the API of a running server. Every failure becomes a {@link CommandFailedException} that says what to do. */
public final class GeoSearchClient {

    private static final String API = "/api/v1";
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(60);
    /** A change waits for those before it, and a large file with a slow database takes minutes. */
    private static final Duration CHANGE_TIMEOUT = Duration.ofMinutes(30);
    static final int TOO_LARGE = 413;
    private static final int TOO_MANY_REQUESTS = 429;
    private static final int MAX_TRIES = 5;
    private static final long LONGEST_WAIT_SECONDS = 60;
    static final String TOO_LARGE_ADVICE = "Raise GEOSEARCH_MAX_UPLOAD_SIZE of the server, or put the file into its "
            + "import folder and run: " + Program.call("sync");
    /** What the user can do, where the server speaks to programs. By the code of the error. */
    private static final Map<String, String> ADVICE = Map.of(
            "DELETIONS_NOT_CONFIRMED", "To delete them, add --delete-missing. To keep them, leave out --replace.",
            "PAYLOAD_TOO_LARGE", TOO_LARGE_ADVICE,
            "NOT_FOUND", "Is --url the address of the server, without a path of its pages?");
    /** Also reads the answers of an older server, which has fewer fields. */
    private static final JsonMapper JSON = JsonMapper.builder()
            .propertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE)
            .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
            .build();

    private final HttpClient http = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(CONNECT_TIMEOUT)
            .build();
    private final String url;
    private final String adminKey;
    private final Consumer<String> notes;

    /**
     * @param url of the server, without a slash at the end
     * @param adminKey sent with changes only, blank for none
     * @param notes takes what the user should know while waiting
     */
    public GeoSearchClient(String url, String adminKey, Consumer<String> notes) {
        this.url = url;
        this.adminKey = adminKey;
        this.notes = notes;
    }

    public String url() {
        return url;
    }

    public Answer<InfoResponse> info() {
        return send(read("/info"), InfoResponse.class);
    }

    public Answer<DatasetStatusResponse> status() {
        return status(READ_TIMEOUT);
    }

    /** @param wait for an answer, at most */
    public Answer<DatasetStatusResponse> status(Duration wait) {
        Answer<DatasetStatusResponse> answer = send(read("/dataset").timeout(wait), DatasetStatusResponse.class);
        if (answer.value().storage() == null) {
            throw notGeoSearch(200);
        }
        return answer;
    }

    /** @param parameters of the API, as {@code text} */
    public Answer<JsonNode> autocomplete(Map<String, String> parameters) {
        return send(read("/autocomplete?" + parameters.entrySet().stream()
                .map(entry -> entry.getKey() + "=" + encoded(entry.getValue()))
                .collect(Collectors.joining("&"))), JsonNode.class);
    }

    public Answer<DatasetChangeResponse> upsert(Path file) throws IOException {
        return upload("POST", "/dataset/places", file);
    }

    public Answer<DatasetChangeResponse> replace(Path file, boolean deleteMissing) throws IOException {
        return upload("PUT", "/dataset?delete_missing=" + deleteMissing, file);
    }

    public Answer<DatasetChangeResponse> sync() {
        return send(change("/dataset/sync").POST(BodyPublishers.noBody()), DatasetChangeResponse.class);
    }

    public Answer<DatasetChangeResponse> delete(Collection<String> ids) {
        return send(change("/dataset/places?" + ids.stream().map(GeoSearchClient::idParameter)
                .collect(Collectors.joining("&"))).DELETE(), DatasetChangeResponse.class);
    }

    public Answer<DatasetChangeResponse> deleteAll() {
        return send(change("/dataset?confirm=true").DELETE(), DatasetChangeResponse.class);
    }

    /** An id in the address of a request, which has a limited length. */
    public static String idParameter(String id) {
        return "id=" + encoded(id);
    }

    /** As a browser sends a file, but read from the disk while it is sent. */
    private Answer<DatasetChangeResponse> upload(String method, String path, Path file) throws IOException {
        String boundary = UUID.randomUUID().toString();
        BodyPublisher body = BodyPublishers.concat(
                BodyPublishers.ofString("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; "
                        + "filename=\"file\"\r\nContent-Type: application/octet-stream\r\n\r\n"),
                BodyPublishers.ofFile(file),
                BodyPublishers.ofString("\r\n--" + boundary + "--\r\n"));
        return send(change(path).header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .method(method, body), DatasetChangeResponse.class);
    }

    private HttpRequest.Builder read(String path) {
        return HttpRequest.newBuilder(URI.create(url + API + path)).timeout(READ_TIMEOUT);
    }

    private HttpRequest.Builder change(String path) {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(url + API + path)).timeout(CHANGE_TIMEOUT);
        if (!adminKey.isBlank()) {
            try {
                request.header("X-API-Key", adminKey);
            } catch (IllegalArgumentException e) {
                // Not its message, which shows the key.
                throw new CommandFailedException("GEOSEARCH_ADMIN_KEY has characters that cannot be sent. Use letters "
                        + "and digits");
            }
        }
        return request;
    }

    private <T> Answer<T> send(HttpRequest.Builder builder, Class<T> type) {
        HttpRequest request = builder.header("Accept", "application/json").build();
        HttpResponse<String> response = exchange(request);
        for (int tries = 1; response.statusCode() == TOO_MANY_REQUESTS && tries < MAX_TRIES; tries++) {
            long seconds = response.headers().firstValueAsLong("Retry-After").orElse(1);
            if (seconds > LONGEST_WAIT_SECONDS) {
                break;
            }
            notes.accept("Too many requests, waiting " + seconds + " s as the server asks.");
            sleep(Duration.ofSeconds(seconds));
            response = exchange(request);
        }
        if (response.statusCode() != 200) {
            throw refused(response);
        }
        try {
            T value = JSON.readValue(response.body(), type);
            if (value != null) {
                return new Answer<>(response.body(), value);
            }
        } catch (JacksonException e) {
            // Something else answers there, such as another program or a sign-in page.
        }
        throw notGeoSearch(200);
    }

    private HttpResponse<String> exchange(HttpRequest request) {
        try {
            return http.send(request, BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (HttpConnectTimeoutException | ConnectException e) {
            throw new CommandFailedException("No server answers at " + url + ". Is GeoSearch running, and is this its "
                    + "address? Another one is given with --url");
        } catch (HttpTimeoutException e) {
            throw new CommandFailedException("The server at " + url + " did not finish within "
                    + request.timeout().orElseThrow().toSeconds() + " seconds. It may still be working, see: "
                    + Program.call("status"));
        } catch (SSLException e) {
            throw new CommandFailedException("No secure connection to " + url + ": " + e.getMessage());
        } catch (IOException e) {
            throw new CommandFailedException("The connection to " + url + " broke. Is this the address of GeoSearch, "
                    + "and does it start with the right one of http:// and https://?");
        } catch (InterruptedException e) {
            throw interrupted();
        }
    }

    private CommandFailedException refused(HttpResponse<String> response) {
        int status = response.statusCode();
        String location = response.headers().firstValue("Location").orElse(null);
        if (location != null) {
            return new CommandFailedException(url + " leads to " + location + ". Give the right address with --url");
        }
        JsonNode problem;
        try {
            problem = JSON.readTree(response.body());
        } catch (JacksonException e) {
            return notGeoSearch(status);
        }
        String code = problem.path("code").asString("");
        if (code.isEmpty()) {
            return notGeoSearch(status);
        }
        String message = code.equals("UNAUTHORIZED")
                ? (adminKey.isBlank()
                        ? "The server needs its admin key for changes. Set GEOSEARCH_ADMIN_KEY in .env or as a variable"
                        : "The server does not accept the admin key. GEOSEARCH_ADMIN_KEY must be the key of " + url)
                : problem.path("detail").asString(code)
                        + (ADVICE.containsKey(code) ? System.lineSeparator() + ADVICE.get(code) : "");
        return new ServerException(message, status, response.body());
    }

    private ServerException notGeoSearch(int status) {
        if (status == TOO_LARGE) {
            return new ServerException("The proxy in front of " + url + " does not take files of this size",
                    status, null);
        }
        return new ServerException(url + " does not answer like GeoSearch (HTTP " + status + "). Is this its address, "
                + "and does a proxy in between let the request through?", status, null);
    }

    private static void sleep(Duration time) {
        try {
            Thread.sleep(time);
        } catch (InterruptedException e) {
            throw interrupted();
        }
    }

    private static CommandFailedException interrupted() {
        Thread.currentThread().interrupt();
        return new CommandFailedException("Interrupted");
    }

    private static String encoded(String text) {
        return URLEncoder.encode(text, StandardCharsets.UTF_8);
    }
}
