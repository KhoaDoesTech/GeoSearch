package com.geosearch.vietmap.client;

import static org.assertj.core.api.Assertions.assertThat;

import com.geosearch.geography.model.Boundary;
import com.geosearch.place.model.GeoPoint;
import com.geosearch.place.model.PlaceInfo;
import com.geosearch.support.VietmapStub;
import java.time.Duration;
import java.util.Collections;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class VietmapClientTest {

    private static final VietmapClient.Response NOTHING = new VietmapClient.Response(List.of(), null);

    @Test
    void sendsTheTextAsItWasTypedAndReadsTheResponse() throws Exception {
        try (VietmapStub stub = VietmapStub.ok("[{\"ref_id\":\"auto:1\",\"name\":\"Chợ Phượng\",\"boundaries\":[{\"id\":12}]}]")) {
            VietmapClient.Response response = stub.client(" key+/= ").search("Chợ Phượng & 18/C", new GeoPoint(10.5, 106.25),
                    Map.of("display_type", "3")).join();

            assertThat(response.error()).isNull();
            assertThat(response.places()).singleElement().satisfies(place -> {
                assertThat(place.name()).isEqualTo("Chợ Phượng");
                assertThat(place.boundaries()).singleElement().extracting(Boundary::id).isEqualTo(12);
            });
            assertThat(stub.requests()).singleElement().satisfies(uri -> {
                assertThat(uri.getPath()).isEqualTo("/api/autocomplete/v4");
                assertThat(uri.getRawQuery().split("&")).containsExactlyInAnyOrder(
                        "apikey=key%2B%2F%3D", "text=Ch%E1%BB%A3%20Ph%C6%B0%E1%BB%A3ng%20%26%2018%2FC", "display_type=3",
                        "focus=10.5%2C106.25");
            });
        }
    }

    @Test
    void showsNameAndAddressWithoutADisplayText() throws Exception {
        try (VietmapStub stub = VietmapStub.ok("[{\"name\":\"Trần Phú\",\"address\":\"Quận 5\",\"display\":null,"
                + "\"data_new\":{\"name\":\"Trần Phú\"}},{\"name\":\"A\",\"display\":\"A, B\"}]")) {
            assertThat(stub.client("key").search("tran phu", null, Map.of()).join().places())
                    .extracting(place -> place.display()).containsExactly("Trần Phú, Quận 5", "A, B");
        }
    }

    @Test
    void omitsFocusWithoutLocation() throws Exception {
        try (VietmapStub stub = VietmapStub.ok("[]")) {
            assertThat(stub.client("test-key").search("cho", null, Map.of()).join()).isEqualTo(NOTHING);
            assertThat(stub.requests()).singleElement()
                    .satisfies(uri -> assertThat(uri.getQuery()).doesNotContain("focus"));
        }
    }

    @Test
    void doesNotCallWithoutKeyOrWithTooShortText() throws Exception {
        try (VietmapStub stub = VietmapStub.ok("[]")) {
            assertThat(stub.client(" ").search("cho phuong", null, Map.of()).join().error()).isEqualTo("VietMap is not configured on the server.");
            assertThat(stub.client("test-key").search("c", null, Map.of()).join()).isEqualTo(NOTHING);
            assertThat(stub.client("test-key").search("--", null, Map.of()).join()).isEqualTo(NOTHING);
            assertThat(stub.requests()).isEmpty();
        }
    }

    @ParameterizedTest
    @CsvSource({"401, API key", "423, quota", "429, Too many", "500, HTTP 500"})
    void explainsHttpErrors(int status, String expected) throws Exception {
        try (VietmapStub stub = new VietmapStub(status, "", Duration.ZERO)) {
            VietmapClient.Response response = stub.client("test-key").search("cho phuong", null, Map.of()).join();

            assertThat(response.places()).isEmpty();
            assertThat(response.error()).contains(expected).doesNotContain("test-key");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"message\":\"x\"}", "<html>", "[{\"name\":", "null", ""})
    void reportsUnexpectedBodies(String body) throws Exception {
        try (VietmapStub stub = VietmapStub.ok(body)) {
            assertThat(stub.client("test-key").search("cho phuong", null, Map.of()).join().error()).contains("VietMap returned an");
        }
    }

    @Test
    void sendsTheSameSearchOnlyOnce() throws Exception {
        try (VietmapStub stub = new VietmapStub(200, "[{\"name\":\"x\"}]", Duration.ofMillis(200));
                ExecutorService users = Executors.newVirtualThreadPerTaskExecutor()) {
            VietmapClient client = stub.client("test-key");
            List<Future<VietmapClient.Response>> running = users.invokeAll(
                    Collections.nCopies(20, () -> client.search("Chợ  Phượng", null, Map.of()).join()));

            for (Future<VietmapClient.Response> response : running) {
                assertThat(response.get().places()).hasSize(1);
            }
            client.search("Chợ Phượng ", null, Map.of()).join();
            assertThat(stub.requests()).hasSize(1);

            client.search("cho phuong", null, Map.of()).join();
            assertThat(stub.requests()).as("accents can make a difference for VietMap").hasSize(2);

            client.search("cho phuong", new GeoPoint(10, 105), Map.of()).join();
            assertThat(stub.requests()).as("another location is another search").hasSize(3);
        }
    }

    @Test
    void leavesVietmapAloneForAMomentAfterAnError() throws Exception {
        try (VietmapStub stub = new VietmapStub(500, "", Duration.ZERO)) {
            VietmapClient client = new VietmapClient(stub.vietmap("test-key", Duration.ofMinutes(1)), new SimpleMeterRegistry());
            client.search("cho", null, Map.of()).join();
            String error = client.search("cho phuong", null, Map.of()).join().error();

            assertThat(client.search("cho ca", null, Map.of()).join().error()).isEqualTo(error).contains("500");
            assertThat(stub.requests()).hasSize(2);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 2})
    void failuresAreNoOutageWhileVietmapAnswersOthers(int seconds) throws Exception {
        try (VietmapStub stub = VietmapStub.failingFor("loi", Duration.ofSeconds(seconds))) {
            VietmapClient client = new VietmapClient(stub.vietmap("test-key", Duration.ofMinutes(1)), new SimpleMeterRegistry());
            client.search("cho", null, Map.of()).join();
            List<CompletableFuture<VietmapClient.Response>> failing = Stream.of("loi", "loi hai")
                    .map(text -> client.search(text, null, Map.of())).toList();
            Thread.sleep(300);
            client.search("cho ca", null, Map.of()).join();

            assertThat(failing).allSatisfy(search -> assertThat(search.join().error()).isNotNull());
            assertThat(client.search("cho phuong", null, Map.of()).join().error()).isNull();
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 2})
    void oneFailureIsNoOutageWhenNobodyElseSearches(int seconds) throws Exception {
        try (VietmapStub stub = VietmapStub.failingFor("loi", Duration.ofSeconds(seconds))) {
            VietmapClient client = new VietmapClient(stub.vietmap("test-key", Duration.ofMinutes(1)), new SimpleMeterRegistry());
            assertThat(client.search("loi", null, Map.of()).join().error()).isNotNull();
            assertThat(client.search("cho", null, Map.of()).join().error()).isNull();
            Thread.sleep(1100);
            assertThat(client.search("loi hai", null, Map.of()).join().error()).isNotNull();
            assertThat(client.search("cho ca", null, Map.of()).join().error()).isNull();
        }
    }

    @Test
    void anAnswerAboutOneSearchEndsTheOutage() throws Exception {
        AtomicInteger status = new AtomicInteger(500);
        try (VietmapStub stub = VietmapStub.answering(status::get)) {
            VietmapClient client = new VietmapClient(stub.vietmap("test-key", Duration.ofMillis(200)), new SimpleMeterRegistry());
            client.search("cho", null, Map.of()).join();
            client.search("cho mo", null, Map.of()).join();
            Thread.sleep(300);
            status.set(400);
            client.search("cho ca", null, Map.of()).join();
            client.search("cho phuong", null, Map.of()).join();

            assertThat(stub.requests()).hasSize(4);
        }
    }

    @Test
    void afterThePauseOneSearchTriesFirst() throws Exception {
        try (VietmapStub stub = new VietmapStub(500, "", Duration.ofMillis(100))) {
            VietmapClient client = new VietmapClient(stub.vietmap("test-key", Duration.ofMillis(500)), new SimpleMeterRegistry());
            client.search("cho", null, Map.of()).join();
            client.search("cho phuong", null, Map.of()).join();
            Thread.sleep(600);
            List<CompletableFuture<VietmapClient.Response>> searches = IntStream.range(0, 10)
                    .mapToObj(i -> client.search("cho " + i, null, Map.of())).toList();

            assertThat(searches).allSatisfy(search -> assertThat(search.join().error()).contains("500"));
            assertThat(stub.requests()).hasSize(3);
        }
    }

    @Test
    void anAnswerThatBreaksOffAlsoStartsAPause() throws Exception {
        try (VietmapStub stub = VietmapStub.breakingOff("[{\"name\":")) {
            VietmapClient client = new VietmapClient(stub.vietmap("test-key", Duration.ofMinutes(1)), new SimpleMeterRegistry());

            assertThat(client.search("cho phuong", null, Map.of()).join().error()).isEqualTo("Cannot reach VietMap.");
            client.search("cho ca", null, Map.of()).join();
            client.search("cho", null, Map.of()).join();
            assertThat(stub.requests()).hasSize(2);
        }
    }

    @Test
    void aSearchThatVietmapRefusesDoesNotStopTheOthers() throws Exception {
        try (VietmapStub stub = new VietmapStub(400, "", Duration.ZERO)) {
            VietmapClient client = new VietmapClient(stub.vietmap("test-key", Duration.ofMinutes(1)), new SimpleMeterRegistry());
            client.search("cho phuong", null, Map.of("cats", "0")).join();
            client.search("cho ca", null, Map.of()).join();

            assertThat(stub.requests()).hasSize(2);
        }
    }

    @Test
    void aLocationThatMovesByAFewMetersIsTheSameSearch() throws Exception {
        try (VietmapStub stub = VietmapStub.ok("[]")) {
            VietmapClient client = stub.client("test-key");
            client.search("cho phuong", new GeoPoint(10.760187, 106.676076), Map.of()).join();
            client.search("cho phuong", new GeoPoint(10.760203, 106.676091), Map.of()).join();

            assertThat(stub.requests()).singleElement()
                    .satisfies(uri -> assertThat(uri.getQuery()).contains("focus=10.7602,106.6761"));
        }
    }

    @Test
    void asksAgainAfterAnError() throws Exception {
        try (VietmapStub stub = new VietmapStub(500, "", Duration.ZERO)) {
            VietmapClient client = stub.client("test-key");
            client.search("cho phuong", null, Map.of()).join();
            client.search("cho phuong", null, Map.of()).join();

            assertThat(stub.requests()).hasSize(2);
        }
    }

    @Test
    void givesUpWhenVietmapIsSlowOrUnreachable() throws Exception {
        VietmapClient client;
        try (VietmapStub stub = new VietmapStub(200, "[]", Duration.ofSeconds(2))) {
            client = stub.client("test-key");
            assertThat(client.search("cho phuong", null, Map.of()).join().error()).contains("Cannot reach VietMap");
        }
        assertThat(client.search("cho phuong", null, Map.of()).join().error()).contains("Cannot reach VietMap");
    }
}
