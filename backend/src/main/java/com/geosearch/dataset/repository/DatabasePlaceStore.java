package com.geosearch.dataset.repository;

import com.geosearch.common.config.InvalidSettingException;
import com.geosearch.common.exception.ApiException;
import com.geosearch.common.exception.ErrorCode;
import com.geosearch.common.util.FreeMemory;
import com.geosearch.dataset.config.DatasetProperties;
import com.geosearch.dataset.importer.PlaceImporter;
import com.geosearch.place.model.Place;
import java.nio.charset.StandardCharsets;
import java.sql.BatchUpdateException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Savepoint;
import java.sql.Statement;
import java.time.Duration;
import java.time.temporal.TemporalAccessor;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.ColumnMapRowMapper;
import org.springframework.jdbc.core.RowMapperResultSetExtractor;

/**
 * The places in a table of a database, one row per name of a place. The table needs the columns id, name and either
 * lat and lng or point; address is optional. A column payload (jsonb or text) keeps the columns of the places that the
 * table does not have, as a JSON object.
 *
 * <p>Changes are made in one transaction, and the changed rows are read back, so that searches use what the database
 * holds, also after its triggers and defaults. The connection is only open while it is used.
 */
public class DatabasePlaceStore implements PlaceStore {

    private static final Logger log = LoggerFactory.getLogger(DatabasePlaceStore.class);
    /** Rows fetched at once, and ids of one IN list or one batch. */
    private static final int CHUNK = 1_000;
    /** Of PostgreSQL: a database that is only read, such as a replica, and a view that takes no changes. */
    private static final Set<String> READ_ONLY_STATES = Set.of("25006", "55000", "42809", "0A000");
    /** Of PostgreSQL: an error that a trigger raises, and a value for a column that the database fills itself. */
    private static final Set<String> REFUSED_STATES = Set.of("P0001", "428C9");
    /** A name, or a quoted name, with an optional schema. */
    private static final Pattern TABLE_NAME = Pattern.compile(
            "(?:[\\p{L}_][\\p{L}\\p{N}_$]*|\"[^\"]+\")(?:\\.(?:[\\p{L}_][\\p{L}\\p{N}_$]*|\"[^\"]+\"))?");

    private final DatabaseUrl url;
    private final String table;
    private final Duration timeout;
    private final int maxRows;
    private final PlaceImporter importer;
    /** The table as it was at the last connection, null before that. */
    private volatile PlaceTable lastTable;

    public DatabasePlaceStore(DatasetProperties.Database config, int maxRows, PlaceImporter importer) {
        this.url = DatabaseUrl.parse(config.url().strip());
        this.table = config.table().strip();
        if (!TABLE_NAME.matcher(table).matches()) {
            throw new InvalidSettingException("GEOSEARCH_DATASET_DATABASE_TABLE", "This is not a table name: " + table);
        }
        this.timeout = config.timeout();
        this.maxRows = maxRows;
        this.importer = importer;
    }

    private interface Work<T> {
        T run(Connection connection) throws SQLException;
    }

    @Override
    public Kind kind() {
        return Kind.DATABASE;
    }

    @Override
    public String description() {
        return "database " + url.redacted() + ", table " + table;
    }

    @Override
    public String storedId(String id) {
        PlaceTable known = lastTable;
        return known == null ? id : known.storedId(id).orElse(id);
    }

    @Override
    public PlaceImporter.Result read() {
        return connect(false, connection -> {
            // Also of an empty table, a wrong one is reported at once.
            describe(connection);
            return places(readAll(connection));
        });
    }

    @Override
    public PlaceImporter.Result upsert(List<Place> places) {
        return connect(true, connection -> {
            PlaceTable columns = describe(connection);
            Map<String, List<Map<String, Object>>> rows = columns.rowsById(places);
            write(connection, columns, rows);
            requireReadable(connection);
            PlaceImporter.Result stored = places(select(connection, columns, rows.keySet()));
            connection.commit();
            return stored;
        });
    }

    @Override
    public Removed remove(Collection<String> ids) {
        return connect(true, connection -> {
            PlaceTable columns = describe(connection);
            Set<String> wanted = ids.stream().map(columns::storedId).flatMap(Optional::stream)
                    .collect(Collectors.toCollection(LinkedHashSet::new));
            Set<String> stored = new LinkedHashSet<>();
            for (List<String> chunk : chunks(wanted)) {
                stored.addAll(storedIds(connection, columns, chunk));
            }
            int rows = delete(connection, columns, stored);
            connection.commit();
            // Also those that were deleted in the table before, which are still searched.
            wanted.addAll(stored);
            return new Removed(rows, wanted);
        });
    }

    @Override
    public PlaceImporter.Result replace(List<Place> places, boolean deleteMissing) {
        return connect(true, connection -> {
            PlaceTable columns = describe(connection);
            Map<String, List<Map<String, Object>>> rows = columns.rowsById(places);
            Set<String> missing = ids(connection, columns);
            missing.removeAll(rows.keySet());
            if (!missing.isEmpty() && !deleteMissing) {
                throw new ApiException(ErrorCode.DELETIONS_NOT_CONFIRMED, missing.size()
                        + " places of the table " + table + " are not in this data and would be deleted. Send "
                        + "delete_missing=true to delete them, or add to the places instead");
            }
            if (rows.isEmpty()) {
                deleteAll(connection);
            } else {
                delete(connection, columns, missing);
                write(connection, columns, rows);
            }
            PlaceImporter.Result stored = places(readAll(connection));
            connection.commit();
            return stored;
        });
    }

    /**
     * Whether the user of the database may change the table. Asks with an update of no row, which changes nothing.
     *
     * @throws ApiException when the database or the table cannot be reached
     */
    public boolean writable() {
        try {
            return connect(true, connection -> {
                PlaceTable columns = describe(connection);
                // Not the id, which can be a column that the database fills itself.
                String name = columns.quoted(columns.placeName());
                try (Statement statement = statement(connection.createStatement())) {
                    statement.executeUpdate("UPDATE " + table + " SET " + name + " = " + name + " WHERE 1 = 0");
                }
                return true;
            });
        } catch (ApiException e) {
            if (e.code() == ErrorCode.DATASET_READ_ONLY) {
                return false;
            }
            throw e;
        }
    }

    private PlaceTable describe(Connection connection) throws SQLException {
        try (Statement statement = statement(connection.createStatement());
                ResultSet none = statement.executeQuery("SELECT * FROM " + table + " WHERE 1 = 0")) {
            lastTable = PlaceTable.of(table, none.getMetaData(), connection.getMetaData().getIdentifierQuoteString());
            return lastTable;
        }
    }

    /** Before the change is made: a table with more rows than are read could never be loaded again. */
    private void requireReadable(Connection connection) throws SQLException {
        try (Statement statement = statement(connection.createStatement());
                ResultSet count = statement.executeQuery("SELECT COUNT(*) FROM " + table)) {
            count.next();
            if (count.getLong(1) > maxRows) {
                throw new ApiException(ErrorCode.INVALID_DATA, "The table " + table + " would have more than "
                        + maxRows + " rows");
            }
        }
    }

    private PlaceImporter.Result places(List<Map<String, Object>> records) {
        return records.isEmpty() ? new PlaceImporter.Result(List.of(), List.of()) : importer.read(records);
    }

    private List<Map<String, Object>> readAll(Connection connection) throws SQLException {
        try (Statement statement = statement(connection.createStatement())) {
            statement.setFetchSize(CHUNK);
            // One more than allowed tells that there are too many, without reading them all.
            statement.setMaxRows(maxRows + 1);
            try (ResultSet results = statement.executeQuery("SELECT * FROM " + table)) {
                return records(results);
            }
        }
    }

    private List<Map<String, Object>> select(Connection connection, PlaceTable columns, Set<String> ids)
            throws SQLException {
        List<Map<String, Object>> records = new ArrayList<>();
        for (List<String> chunk : chunks(ids)) {
            try (PreparedStatement statement = statement(connection.prepareStatement(
                    "SELECT * FROM " + table + " WHERE " + columns.quoted(columns.id()) + " IN " + marks(chunk)))) {
                bind(statement, chunk);
                try (ResultSet results = statement.executeQuery()) {
                    records.addAll(records(results));
                }
            }
        }
        return records;
    }

    private static List<Map<String, Object>> records(ResultSet results) throws SQLException {
        return new RowMapperResultSetExtractor<>(new TextValues()).extractData(results).stream()
                .map(PlaceTable::expanded)
                .toList();
    }

    /** Updates the single rows that are there, inserts the others, and remakes places with several names. */
    private void write(Connection connection, PlaceTable columns, Map<String, List<Map<String, Object>>> rows)
            throws SQLException {
        Map<String, Integer> existing = count(connection, columns, rows.keySet());
        List<String> remade = existing.keySet().stream()
                .filter(id -> existing.get(id) > 1 || rows.get(id).size() > 1)
                .toList();
        delete(connection, columns, remade);
        List<Map<String, Object>> updates = new ArrayList<>();
        List<Map<String, Object>> inserts = new ArrayList<>();
        rows.forEach((id, values) -> {
            if (existing.getOrDefault(id, 0) == 1 && values.size() == 1) {
                updates.add(values.getFirst());
            } else {
                inserts.addAll(values);
            }
        });
        inserts.addAll(update(connection, columns, updates));
        insert(connection, columns, inserts);
    }

    private Map<String, Integer> count(Connection connection, PlaceTable columns, Set<String> ids) throws SQLException {
        String id = columns.quoted(columns.id());
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (List<String> chunk : chunks(ids)) {
            try (PreparedStatement statement = statement(connection.prepareStatement("SELECT " + id
                    + ", COUNT(*) FROM " + table + " WHERE " + id + " IN " + marks(chunk) + " GROUP BY " + id))) {
                bind(statement, chunk);
                try (ResultSet results = statement.executeQuery()) {
                    while (results.next()) {
                        String stored = columns.requireStoredId(results.getString(1));
                        if (!ids.contains(stored)) {
                            throw new ApiException(ErrorCode.INVALID_DATA, "The table " + table + " has the id "
                                    + stored + " and takes one that was sent for the same. Send it as " + stored);
                        }
                        counts.put(stored, results.getInt(2));
                    }
                }
            }
        }
        return counts;
    }

    /** Which of the ids the table has, as it writes them: it can take "AB" for "ab", or a UUID in capitals. */
    private Set<String> storedIds(Connection connection, PlaceTable columns, List<String> ids) throws SQLException {
        String id = columns.quoted(columns.id());
        Savepoint before = connection.setSavepoint();
        try (PreparedStatement statement = statement(connection.prepareStatement(
                "SELECT DISTINCT " + id + " FROM " + table + " WHERE " + id + " IN " + marks(ids)))) {
            bind(statement, ids);
            Set<String> stored = new LinkedHashSet<>();
            try (ResultSet results = statement.executeQuery()) {
                while (results.next()) {
                    stored.add(columns.requireStoredId(results.getString(1)));
                }
            }
            return stored;
        } catch (SQLException e) {
            if (!isRefusedValue(e.getSQLState())) {
                throw e;
            }
            connection.rollback(before);
        }
        // An id that the column cannot hold, such as a word among UUIDs, is not there. The others can be.
        Set<String> stored = new LinkedHashSet<>();
        if (ids.size() > 1) {
            int middle = ids.size() / 2;
            stored.addAll(storedIds(connection, columns, ids.subList(0, middle)));
            stored.addAll(storedIds(connection, columns, ids.subList(middle, ids.size())));
        }
        return stored;
    }

    private Set<String> ids(Connection connection, PlaceTable columns) throws SQLException {
        Set<String> ids = new LinkedHashSet<>();
        try (Statement statement = statement(connection.createStatement())) {
            statement.setFetchSize(CHUNK);
            try (ResultSet results = statement.executeQuery(
                    "SELECT DISTINCT " + columns.quoted(columns.id()) + " FROM " + table)) {
                while (results.next()) {
                    String id = results.getString(1);
                    if (id != null) {
                        ids.add(columns.requireStoredId(id));
                    }
                }
            }
        }
        return ids;
    }

    /** Also the rows without an id, which cannot be used. */
    private void deleteAll(Connection connection) throws SQLException {
        try (Statement statement = statement(connection.createStatement())) {
            statement.executeUpdate("DELETE FROM " + table);
        }
    }

    private int delete(Connection connection, PlaceTable columns, Collection<String> ids) throws SQLException {
        int removed = 0;
        for (List<String> chunk : chunks(ids)) {
            try (PreparedStatement statement = statement(connection.prepareStatement(
                    "DELETE FROM " + table + " WHERE " + columns.quoted(columns.id()) + " IN " + marks(chunk)))) {
                bind(statement, chunk);
                removed += statement.executeUpdate();
            }
        }
        return removed;
    }

    /** The rows that were not there after all, to insert them. */
    private List<Map<String, Object>> update(Connection connection, PlaceTable columns, List<Map<String, Object>> rows)
            throws SQLException {
        List<Map<String, Object>> missing = new ArrayList<>();
        for (List<Map<String, Object>> shape : byColumns(rows)) {
            List<String> set = shape.getFirst().keySet().stream().filter(c -> !c.equals(columns.id())).toList();
            String sql = "UPDATE " + table + " SET "
                    + set.stream().map(column -> columns.quoted(column) + " = ?").collect(Collectors.joining(", "))
                    + " WHERE " + columns.quoted(columns.id()) + " = ?";
            try (PreparedStatement statement = statement(connection.prepareStatement(sql))) {
                for (int start = 0; start < shape.size(); start += CHUNK) {
                    List<Map<String, Object>> chunk = shape.subList(start, Math.min(start + CHUNK, shape.size()));
                    for (Map<String, Object> row : chunk) {
                        List<Object> values = new ArrayList<>(set.stream().map(row::get).toList());
                        values.add(row.get(columns.id()));
                        bind(statement, values);
                        statement.addBatch();
                    }
                    int[] updated = statement.executeBatch();
                    for (int i = 0; i < updated.length; i++) {
                        if (updated[i] == 0) {
                            missing.add(chunk.get(i));
                        }
                    }
                }
            }
        }
        return missing;
    }

    private void insert(Connection connection, PlaceTable columns, List<Map<String, Object>> rows) throws SQLException {
        for (List<Map<String, Object>> shape : byColumns(rows)) {
            List<String> names = List.copyOf(shape.getFirst().keySet());
            String sql = "INSERT INTO " + table + " ("
                    + names.stream().map(columns::quoted).collect(Collectors.joining(", ")) + ") VALUES "
                    + marks(names);
            try (PreparedStatement statement = statement(connection.prepareStatement(sql))) {
                int pending = 0;
                for (Map<String, Object> row : shape) {
                    bind(statement, names.stream().map(row::get).toList());
                    statement.addBatch();
                    if (++pending % CHUNK == 0) {
                        statement.executeBatch();
                    }
                }
                statement.executeBatch();
            }
        }
    }

    /** Rows with the same columns, which one statement can write. */
    private static Collection<List<Map<String, Object>>> byColumns(List<Map<String, Object>> rows) {
        return rows.stream()
                .collect(Collectors.groupingBy(row -> List.copyOf(row.keySet()), LinkedHashMap::new,
                        Collectors.toList()))
                .values();
    }

    private static <T> List<List<T>> chunks(Collection<T> items) {
        List<T> all = List.copyOf(items);
        List<List<T>> chunks = new ArrayList<>();
        for (int start = 0; start < all.size(); start += CHUNK) {
            chunks.add(all.subList(start, Math.min(start + CHUNK, all.size())));
        }
        return chunks;
    }

    private static String marks(List<?> values) {
        return "(" + String.join(", ", Collections.nCopies(values.size(), "?")) + ")";
    }

    private static void bind(PreparedStatement statement, List<?> values) throws SQLException {
        for (int i = 0; i < values.size(); i++) {
            statement.setObject(i + 1, values.get(i));
        }
    }

    private <T extends Statement> T statement(T statement) throws SQLException {
        statement.setQueryTimeout((int) Math.min(Integer.MAX_VALUE, timeout.toSeconds()));
        return statement;
    }

    /** Runs work on a new connection in a transaction, which is rolled back unless the work commits it. */
    private <T> T connect(boolean write, Work<T> work) {
        try (Connection connection = DriverManager.getConnection(url.jdbcUrl(), connectionProperties())) {
            connection.setReadOnly(!write);
            connection.setAutoCommit(false);
            try {
                T result = work.run(connection);
                connection.rollback();
                return result;
            } catch (SQLException | RuntimeException e) {
                try {
                    connection.rollback();
                } catch (SQLException broken) {
                    // The first error tells why, such as a connection that was lost.
                    e.addSuppressed(broken);
                }
                throw e;
            }
        } catch (SQLException e) {
            throw failure(write, e);
        }
    }

    /** An error for the client, without the messages that can hold the password. */
    private ApiException failure(boolean write, SQLException error) {
        SQLException cause = error instanceof BatchUpdateException batch && batch.getNextException() != null
                ? batch.getNextException()
                : error;
        String state = cause.getSQLState() == null ? "" : cause.getSQLState();
        String message = url.redact(cause.getMessage());
        log.warn("Database error with {} (SQLState {}): {}", description(), state, message);
        if (state.equals("42501")) {
            return new ApiException(ErrorCode.DATASET_READ_ONLY,
                    "The database user may not " + (write ? "change" : "read") + " the table " + table);
        }
        if (write && READ_ONLY_STATES.contains(state)) {
            return new ApiException(ErrorCode.DATASET_READ_ONLY,
                    "The table " + table + " cannot be changed: " + message);
        }
        // Also a constraint or a duplicate key.
        if (write && (isRefusedValue(state) || state.startsWith("23") || REFUSED_STATES.contains(state))) {
            return new ApiException(ErrorCode.INVALID_DATA, "The database did not take the data: " + message);
        }
        String reason = switch (state.length() < 2 ? "" : state.substring(0, 2).toUpperCase(Locale.ROOT)) {
            case "08" -> "The database cannot be reached";
            case "28" -> "The database rejects the user or the password";
            case "57" -> "The database did not answer in time";
            default -> state.equals("42P01") || state.equals("42S02")
                    ? "The database has no table " + table
                    : "The database cannot be " + (write ? "changed" : "read");
        };
        return new ApiException(ErrorCode.SOURCE_UNAVAILABLE, reason + " (SQLState " + state
                + "), see the server log");
    }

    /** Whether a value does not fit the type of its column. */
    private static boolean isRefusedValue(String state) {
        return state != null && state.startsWith("22");
    }

    private Properties connectionProperties() {
        Properties properties = new Properties();
        if (url.user() != null) {
            properties.setProperty("user", url.user());
        }
        if (url.password() != null) {
            properties.setProperty("password", url.password());
        }
        if (url.jdbcUrl().startsWith("jdbc:postgresql:")) {
            // Without timeouts a connection that the network drops silently would block forever. Parameters of the URL
            // take precedence.
            properties.setProperty("connectTimeout", "10");
            properties.setProperty("loginTimeout", "30");
            properties.setProperty("socketTimeout", String.valueOf(timeout.toSeconds() + 30));
            properties.setProperty("ApplicationName", "geosearch");
            // Text is cast by the server to the type of its column, such as a date or an integer.
            properties.setProperty("stringtype", "unspecified");
            properties.setProperty("reWriteBatchedInserts", "true");
        }
        return properties;
    }

    /**
     * Rows by column label, with every value as the importer reads it: text, a number, a boolean or null. Binary columns
     * are left empty.
     */
    private static final class TextValues extends ColumnMapRowMapper {

        /** The rows are kept until all are read, so there has to be room for the next ones. */
        @Override
        public Map<String, Object> mapRow(ResultSet rows, int number) throws SQLException {
            if (number % CHUNK == 0) {
                FreeMemory.require(0);
            }
            return super.mapRow(rows, number);
        }

        @Override
        protected Object getColumnValue(ResultSet rows, int index) throws SQLException {
            return switch (super.getColumnValue(rows, index)) {
                case null -> null;
                case String text -> text;
                case Number number -> number;
                case Boolean bool -> bool;
                case java.sql.Timestamp time -> time.toLocalDateTime().toString();
                case java.sql.Date date -> date.toLocalDate().toString();
                case java.sql.Time time -> time.toLocalTime().toString();
                case TemporalAccessor time -> time.toString();
                // H2 gives JSON as bytes. The text of other binary values would only be the address of the array.
                case byte[] bytes -> rows.getMetaData().getColumnTypeName(index).equalsIgnoreCase("JSON")
                        ? new String(bytes, StandardCharsets.UTF_8)
                        : null;
                case Object other -> other.toString();
            };
        }
    }
}
