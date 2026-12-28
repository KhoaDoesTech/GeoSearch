package com.geosearch.dataset.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.spy;

import com.geosearch.common.exception.ApiException;
import com.geosearch.common.exception.ErrorCode;
import com.geosearch.dataset.config.DatasetProperties;
import com.geosearch.dataset.dto.DatasetChangeResponse;
import com.geosearch.dataset.importer.PlaceImporter;
import com.geosearch.dataset.repository.LocalPlaceStore;
import com.geosearch.place.model.Place;
import com.geosearch.search.engine.PlaceSearchEngine;
import com.geosearch.support.SampleData;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Places changed through the API without a database, saved on the server, together with a configured file. */
class DatasetServiceTest {

    @TempDir
    private Path folder;

    private final PlaceImporter importer = spy(new PlaceImporter(SampleData.DIRECTORY));
    private PlaceSearchEngine engine = new PlaceSearchEngine();

    /** A server that starts: the saved places are restored. */
    private DatasetService start(String file) {
        DatasetProperties properties = new DatasetProperties(folder.toString(), file,
                new DatasetProperties.Database("", "places", null));
        DatasetService service = new DatasetService(engine, importer,
                new LocalPlaceStore(folder.toString(), importer), properties, new SimpleMeterRegistry());
        service.restore();
        return service;
    }

    private DatasetService start() {
        return start("");
    }

    private void restart() {
        engine = new PlaceSearchEngine();
    }

    private Path json(String body) throws IOException {
        return Files.writeString(folder.resolve("body-" + UUID.randomUUID() + ".tmp"), body);
    }

    private static String place(String id, String name) {
        return "{\"Id\":\"" + id + "\",\"Name\":\"" + name + "\",\"Point\":\"10,105\"}";
    }

    private static void assertFails(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.code()).isEqualTo(code));
    }

    private Path csv(String content) throws Exception {
        Path file = folder.resolve("source.csv");
        Files.writeString(file, content, StandardCharsets.UTF_8);
        return file;
    }

    @Test
    void placesOfTheApiAreThereAgainAfterARestart() throws Exception {
        DatasetService dataset = start();
        dataset.replaceJson(json("""
                [{"Id":"a","Name":"Chợ Mới","Point":"10,105","Phone":"1"},{"Id":"b","Name":"Chợ Cũ","Point":"10,105"}]
                """), false);
        dataset.upsertJson(json("[{\"Id\":\"c\",\"Name\":\"Chợ Nhỏ\",\"Lat\":10,\"Lng\":105}]"));
        dataset.remove(List.of("b"));

        restart();
        start();

        assertThat(engine.size()).isEqualTo(2);
        assertThat(engine.find("a").getFirst().payload()).containsEntry("Phone", "1").containsEntry("Point", "10,105");
        assertThat(engine.find("c").getFirst().payload()).containsEntry("Lat", "10");
    }

    @Test
    void theLastChangeIsStillKnownAfterARestart() throws Exception {
        start().upsertJson(json("[" + place("a", "Chợ") + "]"));
        Instant changed = Instant.parse("2026-01-02T03:04:05Z");
        Files.setLastModifiedTime(folder.resolve("places.json"), FileTime.from(changed));

        restart();

        assertThat(start().status().updatedAt()).isEqualTo(changed);
    }

    @Test
    void aRestartKeepsPlacesAddedByManyRequests() throws Exception {
        DatasetService dataset = start();
        dataset.replaceJson(json("[" + place("a", "A") + "]"), false);
        dataset.upsertJson(json("[" + place("b", "B") + "," + place("c", "C") + "]"));

        restart();
        start();

        assertThat(engine.size()).isEqualTo(3);
    }

    @Test
    void removingEveryPlaceAlsoRemovesTheSavedFile() throws Exception {
        DatasetService dataset = start();
        dataset.upsertJson(json("[" + place("a", "Chợ") + "]"));
        assertThat(folder.resolve("places.json")).exists();

        assertThat(dataset.remove(List.of("a", "zzz")).removed()).isEqualTo(1);

        assertThat(folder.resolve("places.json")).doesNotExist();
    }

    @Test
    void afterDeletingAllNothingComesBackWithARestart() throws Exception {
        DatasetService dataset = start();
        dataset.upsertJson(json("[" + place("a", "Chợ") + "," + place("b", "Chợ") + "]"));

        assertThat(dataset.clear(true).removed()).isEqualTo(2);
        assertThat(folder.resolve("places.json")).doesNotExist();
        assertThat(dataset.clear(true).removed()).as("again").isZero();

        restart();
        start();
        assertThat(engine.size()).isZero();
    }

    @Test
    void aSavedFileThatCannotBeUsedIsKeptAside() throws Exception {
        Files.writeString(folder.resolve("places.json"), "[{\"Id\":");

        assertThat(start().status().syncError()).contains("damaged", "kept as places.json.broken-");
        assertThat(engine.size()).isZero();
        assertThat(engine.lacksPlaces()).isTrue();

        DatasetService again = start();
        again.upsertJson(json("[" + place("a", "Chợ") + "]"));
        assertThat(again.status().syncError()).as("after the next change").isNull();
        assertThat(copiesKeptAside()).as("one copy, although it was read twice").singleElement()
                .satisfies(copy -> assertThat(copy).hasContent("[{\"Id\":"));
    }

    @Test
    void aSavedFileThatCannotBeReadIsReportedAndNeverOverwritten() throws Exception {
        // A folder of this name cannot be read as a file.
        Files.createDirectory(folder.resolve("places.json"));

        DatasetService dataset = start();

        assertThat(dataset.status().syncError()).contains("cannot be read");
        assertThat(engine.lacksPlaces()).isTrue();
        assertFails(() -> dataset.upsertJson(json("[" + place("a", "Chợ") + "]")), ErrorCode.SOURCE_UNAVAILABLE);
        assertThat(folder.resolve("places.json")).isDirectory();

        // It could only not be read for a moment, as when another program has it open. The loader tries again.
        Files.delete(folder.resolve("places.json"));
        Files.writeString(folder.resolve("places.json"), "[" + place("a", "Chợ") + "," + place("b", "Quán") + "]");
        dataset.upsertJson(json("[" + place("c", "Tiệm") + "]"));
        assertThat(dataset.needsLoading()).isTrue();
        dataset.sync();
        assertThat(dataset.status().syncError()).isNull();
        assertThat(engine.size()).isEqualTo(3);
    }

    @Test
    void searchesKnowWhetherPlacesAreMissingOrThereAreNone() throws Exception {
        DatasetService dataset = start();
        assertThat(engine.lacksPlaces()).as("a new server has none").isFalse();
        dataset.upsertJson(json("[" + place("a", "Chợ") + "]"));
        dataset.clear(true);
        assertThat(engine.lacksPlaces()).as("all deleted").isFalse();

        restart();
        DatasetService withFile = start(csv("Id,Name,Point\na,Chợ,\"10,105\"").toString());
        assertThat(engine.lacksPlaces()).as("not read yet").isTrue();
        withFile.sync();
        assertThat(engine.lacksPlaces()).isFalse();
        csv("nothing");
        assertFails(withFile::sync, ErrorCode.INVALID_DATA);
        assertThat(engine.lacksPlaces()).as("the old places are still there").isFalse();
    }

    @Test
    void savedPlacesThatAreDamagedAreStillMissingAfterReadingAnEmptyFolder() throws Exception {
        Files.writeString(folder.resolve("places.json"), "[{\"Id\":\"a\",\"Name\":\"Chợ");
        DatasetService dataset = start(Files.createDirectory(folder.resolve("import")).toString());

        dataset.sync();

        assertThat(engine.lacksPlaces()).isTrue();
        dataset.upsertJson(json("[" + place("a", "Chợ") + "]"));
        assertThat(engine.lacksPlaces()).isFalse();
    }

    private List<Path> copiesKeptAside() throws Exception {
        try (Stream<Path> files = Files.list(folder)) {
            return files.filter(file -> file.getFileName().toString().startsWith("places.json.broken-")).toList();
        }
    }

    @Test
    void savedRowsThatCannotBeUsedAreKeptAside() throws Exception {
        Files.writeString(folder.resolve("places.json"), "[" + place("a", "Chợ") + "," + place("b", "") + "]");

        start();

        assertThat(engine.all()).extracting(Place::id).containsExactly("a");
        assertThat(copiesKeptAside()).singleElement()
                .satisfies(copy -> assertThat(copy).content().contains("\"b\""));
    }

    @Test
    void placesSentWithOtherColumnNamesAreAllThereAfterARestart() throws Exception {
        DatasetService dataset = start();
        dataset.upsertJson(json("[" + place("a", "Chợ A") + "]"));
        dataset.upsertJson(json("[{\"Mã\":\"b\",\"Tên\":\"Chợ B\",\"Tọa độ\":\"10,105\"}]"));
        dataset.upsertJson(json("[{\"Mã\":\"c\",\"Tên\":\"Chợ C\",\"Vĩ độ\":10,\"Kinh độ\":105,\"Phone\":1}]"));

        restart();
        start();

        assertThat(engine.all()).extracting(Place::name).containsExactly("Chợ A", "Chợ B", "Chợ C");
        assertThat(engine.find("c").getFirst().payload()).containsOnlyKeys("Mã", "Tên", "Vĩ độ", "Kinh độ", "Phone");
        assertThat(copiesKeptAside()).isEmpty();
    }

    @Test
    void savedPlacesThatNeedMoreMemoryAreNeverOverwritten() throws Exception {
        start().replaceJson(json("[" + place("a", "Chợ") + "]"), false);
        engine = spy(new PlaceSearchEngine());
        doThrow(new ApiException(ErrorCode.DATA_TOO_LARGE, "Not enough memory")).when(engine).replace(anyList(), any());

        DatasetService restarted = start();
        assertThat(engine.size()).isZero();
        restarted.upsertJson(json("[" + place("b", "Chợ") + "]"));

        assertThat(folder.resolve("places.json")).content().contains("\"a\"", "\"b\"");
    }

    @Test
    void aFileThatTheServerCannotWriteChangesNothing() throws Exception {
        DatasetService dataset = start();
        // A folder in the way of the temporary file.
        Files.createDirectory(folder.resolve("places.json.tmp"));

        assertFails(() -> dataset.upsertJson(json("[" + place("a", "Chợ") + "]")), ErrorCode.SOURCE_UNAVAILABLE);

        assertThat(engine.size()).isZero();
    }

    @Test
    void aSaveThatFailsLeavesNoPartOfItBehind() throws Exception {
        DatasetService dataset = start();
        // Something in the way of the saved file, so that the complete temporary file cannot take its place.
        Files.createDirectories(folder.resolve("places.json").resolve("folder"));

        assertFails(() -> dataset.replaceJson(json("[" + place("a", "Chợ") + "]"), false), ErrorCode.SOURCE_UNAVAILABLE);

        assertThat(folder.resolve("places.json.tmp")).doesNotExist();
        assertThat(engine.size()).isZero();
    }

    @Test
    void savedPlacesThatCannotBeReadForLackOfMemoryAreNotReplacedByAChange() throws Exception {
        start().replaceJson(json("[" + place("a", "Chợ") + "]"), false);
        doThrow(new ApiException(ErrorCode.DATA_TOO_LARGE, "Not enough memory")).when(importer).readJson(any(Path.class));
        LocalPlaceStore restarted = new LocalPlaceStore(folder.toString(), importer);

        assertFails(restarted::read, ErrorCode.DATA_TOO_LARGE);
        assertFails(() -> restarted.upsert(List.of()), ErrorCode.DATA_TOO_LARGE);

        assertThat(folder.resolve("places.json")).content().contains("\"a\"");
    }

    @Test
    void twoServersWithTheSameFolderDoNotOverwriteEachOther() throws Exception {
        LocalPlaceStore first = new LocalPlaceStore(folder.toString(), importer);
        LocalPlaceStore second = new LocalPlaceStore(folder.toString(), importer);
        List<Place> places = importer.readJson(json("[" + place("a", "Chợ") + "," + place("b", "Chợ") + "]")).places();
        first.read();
        second.read();
        first.upsert(places);

        assertFails(() -> second.upsert(places.subList(0, 1)), ErrorCode.SOURCE_UNAVAILABLE);

        assertThat(new LocalPlaceStore(folder.toString(), importer).read().places()).hasSize(2);
        assertThat(first.remove(List.of("a", "b")).rows()).isEqualTo(2);
    }

    @Test
    void runningOutOfMemoryIsReportedLikeEveryOtherFailure() throws Exception {
        engine = spy(new PlaceSearchEngine());
        DatasetService dataset = start(csv("Id,Name,Point\nf1,Chợ Mới,\"10,105\"\n").toString());
        doThrow(new OutOfMemoryError("Java heap space")).when(engine).replace(anyList());

        assertFails(dataset::sync, ErrorCode.SOURCE_UNAVAILABLE);

        assertThat(dataset.status().syncError()).isEqualTo("The places cannot be loaded, see the server log");
    }

    @Test
    void changesAreMadeInTheOrderTheyArrive() throws Exception {
        DatasetService dataset = start();
        String large = "[" + String.join(",", IntStream.range(0, 3_000)
                .mapToObj(i -> place("l" + i, "Chợ " + i))
                .toList()) + "]";
        CountDownLatch reading = new CountDownLatch(1);
        Path body = json(large);
        doAnswer(read -> {
            reading.countDown();
            return read.callRealMethod();
        }).when(importer).readJson(body);

        Thread first = Thread.ofPlatform().start(() -> {
            try {
                dataset.replaceJson(body, false);
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
        // The small change is sent after the large one has started and must not be overwritten by it.
        assertThat(reading.await(10, TimeUnit.SECONDS)).isTrue();
        dataset.upsertJson(json("[" + place("small", "Chợ Nhỏ") + "]"));
        first.join();

        assertThat(engine.find("small")).hasSize(1);
        assertThat(engine.size()).isEqualTo(3_001);
    }

    @Test
    void onlyTheFirstSkippedRowsAreListed() throws Exception {
        String rows = "[" + String.join(",", IntStream.range(0, 150)
                .mapToObj(i -> "{\"Id\":\"a" + i + "\",\"Name\":\"A\",\"Point\":\"" + (i == 0 ? "1,1" : "x") + "\"}")
                .toList()) + "]";

        DatasetChangeResponse change = start().upsertJson(json(rows));

        assertThat(change.skipped()).isEqualTo(149);
        assertThat(change.skippedRows()).hasSize(100);
    }

    @Test
    void aPlaceThatOverridesOneOfTheFileCanBeRemoved() throws Exception {
        DatasetService dataset = start(csv("Id,Name,Point\nf1,Chợ Mới,\"10,105\"\n").toString());
        dataset.sync();
        dataset.upsertJson(json("[" + place("f1", "Chợ Sửa") + "]"));

        DatasetChangeResponse change = dataset.remove(List.of("f1"));

        assertThat(change.removed()).isEqualTo(1);
        assertThat(change.places()).isEqualTo(1);
        assertThat(engine.find("f1")).extracting(Place::name).containsExactly("Chợ Mới");
        assertFails(() -> dataset.remove(List.of("f1")), ErrorCode.DATASET_READ_ONLY);
    }

    @Test
    void thePlacesOfTheFileAreKeptAndCanBeAddedToAndOverridden() throws Exception {
        Path file = csv("Id,Name,Point\nf1,Chợ Mới,\"10,105\"\nf2,Chợ Cũ,\"10,105\"\n");
        DatasetService dataset = start(file.toString());
        assertThat(dataset.status().hasSource()).isTrue();
        dataset.sync();

        dataset.upsertJson(json("[" + place("f1", "Chợ Sửa") + "," + place("a", "Chợ Thêm") + "]"));

        assertThat(engine.size()).isEqualTo(3);
        assertThat(engine.find("f1")).extracting(Place::name).containsExactly("Chợ Sửa");
        assertThat(dataset.status().files()).containsExactly("source.csv");

        // Replacing only replaces what was uploaded.
        dataset.replaceJson(json("[" + place("b", "Chợ Khác") + "]"), false);
        assertThat(engine.all()).extracting(Place::id).containsExactlyInAnyOrder("f1", "f2", "b");
        assertThat(engine.find("f1")).extracting(Place::name).containsExactly("Chợ Mới");

        assertFails(() -> dataset.remove(List.of("b", "f2")), ErrorCode.DATASET_READ_ONLY);
        assertThat(engine.size()).isEqualTo(3);
    }

    @Test
    void theFileIsReadAgainOnRequestAndAFileThatCannotBeReadLeavesThePlaces() throws Exception {
        Path file = csv("Id,Name,Point\nf1,Chợ Mới,\"10,105\"\n");
        DatasetService dataset = start(file.toString());
        dataset.sync();
        csv("Id,Name,Point\nf1,Chợ Mới,\"10,105\"\nf2,Chợ Cũ,\"10,105\"\n");

        DatasetChangeResponse change = dataset.sync();

        assertThat(change.added()).isEqualTo(1);
        assertThat(change.replaced()).isZero();
        Files.delete(file);
        assertFails(dataset::sync, ErrorCode.SOURCE_UNAVAILABLE);
        assertThat(engine.size()).isEqualTo(2);
        assertThat(dataset.status().syncError()).isEqualTo("The file source.csv does not exist");
        csv("Id,Name\n");
        assertFails(dataset::sync, ErrorCode.INVALID_DATA);
        assertThat(engine.size()).isEqualTo(2);
    }

    @Test
    void withoutAFileOrDatabaseThereIsNothingToSync() {
        assertFails(start()::sync, ErrorCode.NO_DATA_SOURCE);
    }
}
