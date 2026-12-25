package com.geosearch.dataset.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.geosearch.common.exception.ApiException;
import com.geosearch.common.exception.ErrorCode;
import com.geosearch.common.io.TableReader;
import com.geosearch.dataset.config.DatasetProperties;
import com.geosearch.dataset.dto.DatasetChangeResponse;
import com.geosearch.dataset.importer.PlaceImporter;
import com.geosearch.dataset.repository.DatabasePlaceStore;
import com.geosearch.dataset.repository.PlaceStore;
import com.geosearch.place.model.Place;
import com.geosearch.search.engine.PlaceSearchEngine;
import com.geosearch.support.SampleData;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The places of a database, here H2 in memory, alone and together with a file. */
class DatasetDatabaseTest {

    private static final String URL = "jdbc:h2:mem:dataset;DB_CLOSE_DELAY=-1";

    @TempDir
    private Path folder;

    private Connection database;
    private final PlaceSearchEngine engine = new PlaceSearchEngine();

    @BeforeEach
    void createTheTable() throws SQLException {
        database = DriverManager.getConnection(URL);
        execute("CREATE TABLE places (id VARCHAR(20), name VARCHAR(100), point VARCHAR(50))");
        execute("INSERT INTO places VALUES ('s1', 'Chợ Đội Cấn', '21.035,105.827'), ('s2', 'Chợ Cũ', '10,105')");
    }

    @AfterEach
    void dropTheTable() throws SQLException {
        execute("DROP ALL OBJECTS");
        database.close();
    }

    private void execute(String sql) throws SQLException {
        try (Statement statement = database.createStatement()) {
            statement.execute(sql);
        }
    }

    private DatasetService service(String file) {
        PlaceImporter importer = new PlaceImporter(SampleData.DIRECTORY, new TableReader.Limits(1_000, 50));
        DatasetProperties.Database config = new DatasetProperties.Database(URL, "places", Duration.ofMinutes(1));
        DatasetProperties properties = new DatasetProperties(1_000, 50, "", file, config);
        return new DatasetService(engine, importer, new DatabasePlaceStore(config, 1_000, importer), properties,
                new SimpleMeterRegistry());
    }

    private static InputStream json(String body) {
        return new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void readsTheTableOnRequestAndKeepsThePlacesWhenItCannot() throws Exception {
        DatasetService dataset = service("");
        assertThat(dataset.status().hasSource()).isTrue();
        assertThat(engine.size()).as("read after the start").isZero();
        dataset.sync();
        assertThat(dataset.status().storage()).isEqualTo(PlaceStore.Kind.DATABASE);
        assertThat(engine.size()).isEqualTo(2);

        execute("UPDATE places SET name = 'Chợ Kim Mã' WHERE id = 's1'");
        execute("DELETE FROM places WHERE id = 's2'");
        DatasetChangeResponse change = dataset.sync();

        assertThat(change.replaced()).isEqualTo(1);
        assertThat(change.removed()).isEqualTo(1);
        assertThat(engine.find("s1")).extracting(Place::name).containsExactly("Chợ Kim Mã");

        execute("ALTER TABLE places RENAME TO gone");
        assertThatThrownBy(dataset::sync).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.code()).isEqualTo(ErrorCode.SOURCE_UNAVAILABLE));
        assertThat(engine.size()).isEqualTo(1);
        assertThat(dataset.status().syncError()).contains("has no table places");
    }

    @Test
    void anEmptyTableEmptiesThePlaces() throws Exception {
        DatasetService dataset = service("");
        dataset.sync();

        execute("DELETE FROM places");
        dataset.sync();

        assertThat(engine.size()).isZero();
    }

    @Test
    void changesGoToTheDatabaseAndAreSearched() throws Exception {
        DatasetService dataset = service("");
        dataset.sync();

        dataset.upsertJson(json("[{\"Id\":\"s3\",\"Name\":\"Chợ Mới\",\"Point\":\"10,105\"}]"));
        dataset.remove(List.of("s1"));

        assertThat(engine.all()).extracting(Place::id).containsExactlyInAnyOrder("s2", "s3");
        dataset.sync();
        assertThat(engine.all()).extracting(Place::id).containsExactlyInAnyOrder("s2", "s3");
    }

    @Test
    void removesAPlaceThatWasDeletedInTheTableBefore() throws Exception {
        DatasetService dataset = service("");
        dataset.sync();
        execute("DELETE FROM places WHERE id = 's1'");

        assertThat(dataset.remove(List.of("s1")).removed()).isEqualTo(1);

        assertThat(engine.all()).extracting(Place::id).containsExactly("s2");
    }

    @Test
    void removesAPlaceByAnotherSpellingOfItsNumber() throws Exception {
        execute("DROP TABLE places");
        execute("CREATE TABLE places (id INTEGER, name VARCHAR(100), point VARCHAR(50))");
        execute("INSERT INTO places VALUES (7, 'Chợ Bảy', '10,105'), (8, 'Chợ Tám', '10,105')");
        DatasetService dataset = service("");
        dataset.sync();

        assertThat(dataset.remove(List.of("007", "x")).removed()).isEqualTo(1);

        assertThat(engine.all()).extracting(Place::id).containsExactly("8");
    }

    @Test
    void findsAPlaceOfAFileByItsIdAsItIsAndOneOfTheTableByItsNumber() throws Exception {
        execute("DROP TABLE places");
        execute("CREATE TABLE places (id INTEGER, name VARCHAR(100), point VARCHAR(50))");
        execute("INSERT INTO places VALUES (7, 'Chợ Bảy', '10,105'), (8, 'Chợ Tám', '10,105')");
        Path file = Files.writeString(folder.resolve("a.csv"), "Id,Name,Point\n007,Kho Bảy,\"10,105\"\n");
        DatasetService dataset = service(file.toString());
        dataset.sync();

        assertThat(dataset.find("007")).singleElement().extracting(row -> row.get("Name")).isEqualTo("Kho Bảy");
        assertThat(dataset.find("008")).hasSize(1);
    }

    @Test
    void replacingTheTableNeedsAConfirmationAndARefusalChangesNothing() throws Exception {
        DatasetService dataset = service("");
        dataset.sync();
        String one = "[{\"Id\":\"s3\",\"Name\":\"Chợ Mới\",\"Point\":\"10,105\"}]";

        assertThatThrownBy(() -> dataset.replaceJson(json(one), false)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.code()).isEqualTo(ErrorCode.DELETIONS_NOT_CONFIRMED));
        assertThat(engine.size()).isEqualTo(2);

        assertThat(dataset.replaceJson(json(one), true).removed()).isEqualTo(2);
        assertThat(engine.all()).extracting(Place::id).containsExactly("s3");
    }

    @Test
    void deletingAllAlsoDeletesTheRowsThatCannotBeUsedAndKeepsThePlacesOfTheFile() throws Exception {
        execute("INSERT INTO places VALUES (NULL, 'Chợ Không Mã', '10,105')");
        Path file = folder.resolve("places.csv");
        Files.writeString(file, "Id,Name,Point\nf1,Chợ Từ File,\"10,105\"\n", StandardCharsets.UTF_8);
        DatasetService dataset = service(file.toString());
        dataset.sync();

        assertThatThrownBy(() -> dataset.clear(false)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.code()).isEqualTo(ErrorCode.DELETIONS_NOT_CONFIRMED));
        assertThat(engine.size()).isEqualTo(3);

        assertThat(dataset.clear(true).removed()).isEqualTo(2);
        assertThat(engine.all()).extracting(Place::id).containsExactly("f1");
        assertThat(dataset.sync().skipped()).as("rows left in the table").isZero();
    }

    @Test
    void aFileThatCannotBeUsedDoesNotKeepTheDatabaseFromBeingLoaded() throws Exception {
        Path file = folder.resolve("places.csv");
        Files.writeString(file, "Name\nChợ\n", StandardCharsets.UTF_8);
        DatasetService dataset = service(file.toString());

        assertThat(dataset.sync().skipped()).isEqualTo(1);

        assertThat(engine.size()).isEqualTo(2);
        assertThat(dataset.status().syncError()).startsWith("places.csv: The columns Id, Name and Point are required");
    }

    @Test
    void theDatabaseCountsForAnIdThatTheFileHasToo() throws SQLException, IOException {
        Path file = folder.resolve("places.csv");
        Files.writeString(file, "Id,Name,Point\ns1,Chợ Từ File,\"10,105\"\nf1,Chợ Khác,\"10,105\"\n",
                StandardCharsets.UTF_8);
        DatasetService dataset = service(file.toString());

        dataset.sync();

        assertThat(engine.size()).isEqualTo(3);
        assertThat(engine.find("s1")).extracting(Place::name).containsExactly("Chợ Đội Cấn");
        assertThat(dataset.remove(List.of("s1")).removed()).isEqualTo(1);
        assertThat(engine.find("s1")).extracting(Place::name).containsExactly("Chợ Từ File");
        assertThatThrownBy(() -> dataset.remove(List.of("s1"))).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.code()).isEqualTo(ErrorCode.DATASET_READ_ONLY));
    }
}
