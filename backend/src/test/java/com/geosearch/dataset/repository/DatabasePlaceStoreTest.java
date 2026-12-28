package com.geosearch.dataset.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.geosearch.common.exception.ApiException;
import com.geosearch.common.exception.ErrorCode;
import com.geosearch.dataset.config.DatasetProperties;
import com.geosearch.dataset.importer.PlaceImporter;
import com.geosearch.place.model.Place;
import com.geosearch.support.SampleData;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Reads and changes a table, here of an H2 database in memory. */
class DatabasePlaceStoreTest {

    private static final String URL = "jdbc:h2:mem:places;DB_CLOSE_DELAY=-1";

    private Connection database;

    @BeforeEach
    void createTheTable() throws SQLException {
        database = DriverManager.getConnection(URL);
        execute("""
                CREATE TABLE places (id VARCHAR(20), name VARCHAR(100), address VARCHAR(200),
                    lat DECIMAL(9, 6), lng DECIMAL(9, 6), opened DATE, rating DOUBLE, phone VARCHAR(20))""");
        execute("""
                INSERT INTO places VALUES
                    ('s1', 'Chợ Đội Cấn', '12 Đội Cấn, Quận Ba Đình, Hà Nội', 21.035, 105.827, DATE '2024-05-01',
                     4.5, '1900'),
                    ('s2', 'Chợ Trần Phú', '197 Trần Phú, Phường 4, Quận 5, TP.HCM', 10.757, 106.676, NULL, NULL,
                     NULL)""");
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

    /** Each row of a query with its columns separated by "|", in the order of the query. */
    private List<String> query(String sql) throws SQLException {
        try (Statement statement = database.createStatement(); ResultSet results = statement.executeQuery(sql)) {
            List<String> rows = new ArrayList<>();
            while (results.next()) {
                List<String> cells = new ArrayList<>();
                for (int i = 1; i <= results.getMetaData().getColumnCount(); i++) {
                    cells.add(String.valueOf(results.getString(i)));
                }
                rows.add(String.join("|", cells));
            }
            return rows;
        }
    }

    private static DatabasePlaceStore store(String url, String table) {
        return new DatabasePlaceStore(new DatasetProperties.Database(url, table, Duration.ofMinutes(1)),
                new PlaceImporter(SampleData.DIRECTORY));
    }

    private static DatabasePlaceStore store() {
        return store(URL, "places");
    }

    /** Places as the API reads them from a JSON body. */
    private static List<Place> places(String... objects) {
        String json = "[" + String.join(",", objects) + "]";
        return SampleData.readJson(json).places();
    }

    private static void assertFails(ThrowingCallable call, ErrorCode code, String message) {
        assertThatThrownBy(call).isInstanceOfSatisfying(ApiException.class, e -> {
            assertThat(e.code()).isEqualTo(code);
            assertThat(e.getMessage()).contains(message);
        });
    }

    @Test
    void readsEveryColumnOfTheTable() {
        List<Place> places = store().read().places();

        assertThat(places).extracting(Place::id).containsExactly("s1", "s2");
        assertThat(places.getFirst().payload()).containsEntry("LAT", "21.035").containsEntry("OPENED", "2024-05-01")
                .containsEntry("RATING", "4.5").containsEntry("PHONE", "1900");
        assertThat(places.getFirst().address().areas().old()).isNotEmpty();
        assertThat(places.get(1).payload()).containsEntry("OPENED", "").containsEntry("RATING", "");
    }

    @Test
    void updatesRowsInsertsNewOnesAndKeepsColumnsThatAreNotSent() throws SQLException {
        PlaceImporter.Result stored = store().upsert(places(
                "{\"Id\":\"s1\",\"Name\":\"Chợ Kim Mã\",\"Point\":\"21.03,105.82\"}",
                "{\"Id\":\"s3\",\"Name\":\"Chợ Mới\",\"Point\":\"10,105\",\"Phone\":\"028\"}"));

        assertThat(stored.places()).extracting(Place::name).containsExactlyInAnyOrder("Chợ Kim Mã", "Chợ Mới");
        assertThat(query("SELECT id, name, address, lat, phone FROM places ORDER BY id")).containsExactly(
                "s1|Chợ Kim Mã|12 Đội Cấn, Quận Ba Đình, Hà Nội|21.030000|1900",
                "s2|Chợ Trần Phú|197 Trần Phú, Phường 4, Quận 5, TP.HCM|10.757000|null",
                "s3|Chợ Mới|null|10.000000|028");
    }

    @Test
    void aPlaceWithSeveralNamesIsRemade() throws SQLException {
        store().upsert(places(
                "{\"Id\":\"s1\",\"Name\":\"Chợ A\",\"Point\":\"10,105\"}",
                "{\"Id\":\"s1\",\"Name\":\"Chợ B\",\"Point\":\"10,105\"}"));

        assertThat(query("SELECT name FROM places WHERE id = 's1' ORDER BY name")).containsExactly("Chợ A", "Chợ B");

        store().upsert(places("{\"Id\":\"s1\",\"Name\":\"Chợ C\",\"Point\":\"10,105\"}"));

        assertThat(query("SELECT name FROM places WHERE id = 's1'")).containsExactly("Chợ C");
    }

    @Test
    void aColumnTheTableDoesNotHaveNeedsAPayloadColumn() throws SQLException {
        List<Place> withFax = places("{\"Id\":\"s1\",\"Name\":\"Chợ\",\"Point\":\"10,105\",\"Fax\":\"3\"}");

        assertFails(() -> store().upsert(withFax), ErrorCode.INVALID_DATA, "The table places has no column Fax");
        assertThat(query("SELECT name FROM places WHERE id = 's1'")).as("nothing changed")
                .containsExactly("Chợ Đội Cấn");

        execute("ALTER TABLE places ADD COLUMN payload VARCHAR");
        PlaceImporter.Result stored = store().upsert(withFax);

        assertThat(query("SELECT payload FROM places WHERE id = 's1'")).containsExactly("{\"Fax\":\"3\"}");
        assertThat(stored.places().getFirst().payload()).containsEntry("Fax", "3").doesNotContainKey("PAYLOAD");
        assertThat(store().read().places()).filteredOn(place -> place.id().equals("s1")).first()
                .satisfies(place -> assertThat(place.payload()).containsEntry("Fax", "3"));
    }

    @Test
    void removesRows() throws SQLException {
        assertThat(store().remove(List.of("s1", "s1", "zzz")).rows()).isEqualTo(1);

        assertThat(query("SELECT id FROM places")).containsExactly("s2");
    }

    @Test
    void replacingNeedsAConfirmationToDeleteRows() throws SQLException {
        List<Place> one = places("{\"Id\":\"s3\",\"Name\":\"Chợ Mới\",\"Point\":\"10,105\"}");

        assertFails(() -> store().replace(one, false), ErrorCode.DELETIONS_NOT_CONFIRMED,
                "2 places of the table places are not in this data and would be deleted");
        assertThat(query("SELECT id FROM places ORDER BY id")).containsExactly("s1", "s2");

        assertThat(store().replace(one, true).places()).extracting(Place::id).containsExactly("s3");
        assertThat(query("SELECT id FROM places")).containsExactly("s3");
    }

    @Test
    void manyRowsAreWrittenInChunks() throws SQLException {
        List<Place> many = places(IntStream.range(0, 2_500)
                .mapToObj(i -> "{\"Id\":\"m" + i + "\",\"Name\":\"Chợ " + i + "\",\"Point\":\"10,105\"}")
                .collect(Collectors.joining(",")));

        assertThat(store().upsert(many).places()).hasSize(2_500);
        assertThat(store().upsert(many).places()).hasSize(2_500);
        assertThat(query("SELECT COUNT(*) FROM places")).containsExactly("2502");
        assertThat(store().remove(many.stream().map(Place::id).toList()).rows()).isEqualTo(2_500);
    }

    @Test
    void numberIdsAreComparedAsNumbers() throws SQLException {
        execute("CREATE TABLE numbered (id INTEGER, name VARCHAR(50), point VARCHAR(50))");
        execute("INSERT INTO numbered VALUES (7, 'Chợ', '10,105')");
        DatabasePlaceStore store = store(URL, "numbered");

        store.upsert(places("{\"Id\":\"007\",\"Name\":\"Chợ Bảy\",\"Point\":\"10,105\"}"));

        assertThat(query("SELECT id, name FROM numbered")).containsExactly("7|Chợ Bảy");
        assertThat(List.of(store.storedId("007"), store.storedId("x"))).as("as it is searched").containsExactly("7", "x");
        assertFails(() -> store.upsert(places("{\"Id\":\"x\",\"Name\":\"Chợ\",\"Point\":\"10,105\"}")),
                ErrorCode.INVALID_DATA, "Id x is not a number");
        assertThat(store.remove(List.of("x", "1e2000000000", "7.0"))).satisfies(removed -> {
            assertThat(removed.rows()).isEqualTo(1);
            assertThat(removed.ids()).as("as it was read").contains("7").doesNotContain("7.0");
        });
    }

    @Test
    void whatCannotBeReadBackIsNotChanged() throws SQLException {
        PlaceImporter full = mock(PlaceImporter.class);
        when(full.read(anyList())).thenThrow(new ApiException(ErrorCode.DATA_TOO_LARGE, "Not enough memory"));
        DatabasePlaceStore store = new DatabasePlaceStore(
                new DatasetProperties.Database(URL, "places", Duration.ofMinutes(1)), full);
        List<Place> added = places("{\"Id\":\"s3\",\"Name\":\"Chợ\",\"Point\":\"10,105\"}");

        assertFails(() -> store.replace(added, true), ErrorCode.DATA_TOO_LARGE, "Not enough memory");
        assertFails(() -> store.upsert(added), ErrorCode.DATA_TOO_LARGE, "Not enough memory");

        assertThat(query("SELECT id FROM places ORDER BY id")).containsExactly("s1", "s2");
    }

    @Test
    void idsOfAFixedLengthAreReadWithoutTheirPadding() throws SQLException {
        execute("CREATE TABLE padded (id CHAR(10), name VARCHAR(50), point VARCHAR(50))");
        DatabasePlaceStore store = store(URL, "padded");
        store.upsert(places("{\"Id\":\"a\",\"Name\":\"Chợ\",\"Point\":\"10,105\"}"));

        store.upsert(places("{\"Id\":\"a\",\"Name\":\"Chợ Mới\",\"Point\":\"10,105\"}"));

        assertThat(store.read().places()).singleElement().satisfies(place -> {
            assertThat(place.id()).isEqualTo("a");
            assertThat(place.name()).isEqualTo("Chợ Mới");
        });
    }

    @Test
    void anIdThatTheTableTakesForAnotherOneIsRefused() throws SQLException {
        execute("CREATE TABLE lenient (id VARCHAR_IGNORECASE(10), name VARCHAR(50), point VARCHAR(50))");
        execute("INSERT INTO lenient VALUES ('ab', 'Chợ', '10,105')");

        assertFails(() -> store(URL, "lenient").upsert(
                        places("{\"Id\":\"AB\",\"Name\":\"Chợ\",\"Point\":\"10,105\"}")),
                ErrorCode.INVALID_DATA, "Send it as ab");
        assertThat(store(URL, "lenient").remove(List.of("AB")).ids()).as("as it was read").contains("ab");
    }

    @Test
    void idsThatTheColumnCannotHoldAreNotThereToRemove() throws SQLException {
        String id = "6f0c1a52-9f1e-4c39-8a55-0d6c5a1c2b3d";
        execute("CREATE TABLE unique_ids (id UUID, name VARCHAR(50), point VARCHAR(50))");
        execute("INSERT INTO unique_ids VALUES ('" + id + "', 'Chợ', '10,105')");
        DatabasePlaceStore store = store(URL, "unique_ids");

        assertThat(store.remove(List.of("x")).rows()).isZero();
        assertThat(store.remove(List.of("x", id.toUpperCase(Locale.ROOT), "y")).ids()).contains(id);
        assertThat(query("SELECT id FROM unique_ids")).isEmpty();
    }

    @Test
    void aPayloadWithTheJsonNullIsEmpty() throws SQLException {
        execute("CREATE TABLE sparse (id VARCHAR(10), name VARCHAR(50), point VARCHAR(50), payload VARCHAR(50))");
        execute("INSERT INTO sparse VALUES ('a', 'Chợ', '10,105', 'null')");

        assertThat(store(URL, "sparse").read().places()).singleElement()
                .satisfies(place -> assertThat(place.payload()).doesNotContainKey("PAYLOAD"));
        execute("UPDATE sparse SET payload = NULL");
        assertThat(store(URL, "sparse").read().places()).singleElement()
                .satisfies(place -> assertThat(place.payload()).doesNotContainKey("PAYLOAD").containsKey("POINT"));
    }

    @Test
    void aTableCanHaveAPointAndOnlyOneOfLatAndLng() throws SQLException {
        execute("CREATE TABLE half (id VARCHAR(10), name VARCHAR(50), point VARCHAR(50), lat DECIMAL(9, 6))");

        store(URL, "half").upsert(places("{\"Id\":\"a\",\"Name\":\"Chợ\",\"Point\":\"10,105\"}"));

        assertThat(query("SELECT point, lat FROM half")).containsExactly("10,105|10.000000");
    }

    @Test
    void anEmptyTableHasNoPlaces() throws SQLException {
        execute("DELETE FROM places");

        assertThat(store().read().places()).isEmpty();
    }

    @Test
    void saysWhatIsWrongWithoutThePassword() throws SQLException {
        assertFails(store(URL, "missing")::read, ErrorCode.SOURCE_UNAVAILABLE, "The database has no table missing");
        execute("CREATE TABLE unusable (id VARCHAR(20))");
        assertFails(store(URL, "unusable")::read, ErrorCode.INVALID_DATA,
                "needs the columns id, name and either lat and lng or point");
        assertFails(() -> store(URL, "unusable").remove(List.of("a")), ErrorCode.INVALID_DATA,
                "needs the columns id, name and either lat and lng or point");
        assertFails(store(URL + ";USER=sa;PASSWORD=hunter2", "places")::read, ErrorCode.SOURCE_UNAVAILABLE,
                "rejects the user or the password");
        assertThat(store(URL + ";PASSWORD=hunter2", "places").description()).doesNotContain("hunter2");
    }

    @Test
    void tellsWhetherTheUserMayChangeTheTable() throws SQLException {
        assertThat(store().writable()).isTrue();
        assertThat(query("SELECT id FROM places ORDER BY id")).containsExactly("s1", "s2");
        assertFails(store(URL, "missing")::writable, ErrorCode.SOURCE_UNAVAILABLE,
                "The database has no table missing");

        Driver readOnly =
                database("jdbc:read-only", new SQLException("permission denied for table places", "42501"));
        DriverManager.registerDriver(readOnly);
        try {
            assertThat(store("jdbc:read-only", "places").writable()).isFalse();
            assertThat(store("jdbc:read-only", "places").read().places()).hasSize(2);
        } finally {
            DriverManager.deregisterDriver(readOnly);
        }
    }

    /** The same table that refuses changes with an error of PostgreSQL. H2 has other ones. */
    private static Driver database(String url, SQLException refusal) throws SQLException {
        Driver driver = mock(Driver.class);
        when(driver.connect(eq(url), any())).thenAnswer(call -> {
            Connection real = DriverManager.getConnection(URL);
            Connection connection = mock(Connection.class, delegatesTo(real));
            doAnswer(create -> {
                Statement statement = mock(Statement.class, delegatesTo(real.createStatement()));
                doThrow(refusal).when(statement).executeUpdate(anyString());
                return statement;
            }).when(connection).createStatement();
            return connection;
        });
        return driver;
    }

    @Test
    void saysWhatATriggerRefuses() throws SQLException {
        Driver refusing = database("jdbc:trigger", new SQLException("Phone is missing", "P0001"));
        DriverManager.registerDriver(refusing);
        try {
            assertFails(() -> store("jdbc:trigger", "places").writable(), ErrorCode.INVALID_DATA,
                    "The database did not take the data: Phone is missing");
        } finally {
            DriverManager.deregisterDriver(refusing);
        }
    }

    @ParameterizedTest
    @CsvSource({
            "08006, The database cannot be reached",
            "57014, The database did not answer in time",
            "57P01, The database is starting or was stopped",
            "57P03, The database is starting or was stopped",
    })
    void saysWhyTheDatabaseIsGone(String state, String reason) throws SQLException {
        Driver gone = mock(Driver.class);
        when(gone.connect(eq("jdbc:gone"), any())).thenThrow(new SQLException("gone", state));
        DriverManager.registerDriver(gone);
        try {
            assertFails(store("jdbc:gone", "places")::read, ErrorCode.SOURCE_UNAVAILABLE, reason);
        } finally {
            DriverManager.deregisterDriver(gone);
        }
    }

    @Test
    void refusesATableNameThatCouldChangeAQuery() {
        assertThatThrownBy(() -> store(URL, "places; DROP TABLE places"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(store(URL, "public.places").read().places()).hasSize(2);
    }
}
