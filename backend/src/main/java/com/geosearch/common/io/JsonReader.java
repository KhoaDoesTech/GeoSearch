package com.geosearch.common.io;

import com.geosearch.common.exception.ApiException;
import com.geosearch.common.exception.ErrorCode;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.core.TokenStreamLocation;
import tools.jackson.core.exc.JacksonIOException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** A JSON array of objects, in UTF-8: {@code [{"Id": "a", "Name": "Chợ Mới", "Point": "10.5,105.5"}]}. */
public final class JsonReader implements TableReader {

    private static final String NOT_AN_ARRAY = "JSON must be an array of objects, in UTF-8";
    private static final JsonMapper JSON = JsonMapper.builder()
            // Coordinates stay exactly as they were sent.
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            // After each record there is the next one.
            .disable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();

    /** Reads one record after the other, so that the memory is checked before all of them are in it. */
    @Override
    public Table read(Path file) throws IOException {
        Table.Builder table = new Table.Builder();
        try (InputStream in = Files.newInputStream(file); JsonParser parser = JSON.createParser(in)) {
            boolean array = parser.nextToken() == JsonToken.START_ARRAY;
            for (int row = 1; array && parser.nextToken() == JsonToken.START_OBJECT; row++) {
                table.add(record(parser, row));
            }
            if (!array || parser.currentToken() != JsonToken.END_ARRAY || parser.nextToken() != null) {
                throw new ApiException(ErrorCode.INVALID_REQUEST, NOT_AN_ARRAY);
            }
        } catch (JacksonIOException e) {
            // The file cannot be read, which says nothing about what is in it.
            throw e.getCause();
        } catch (JacksonException e) {
            TokenStreamLocation at = e.getLocation();
            throw new ApiException(ErrorCode.INVALID_REQUEST, at == null || at.getLineNr() < 1 ? NOT_AN_ARRAY
                    : "The JSON is not valid at line " + at.getLineNr() + ", column " + at.getColumnNr()
                            + ". It must be an array of objects, in UTF-8", e);
        }
        return table.build();
    }

    /** Value by value, because one record can be the whole file. */
    private static Map<String, Object> record(JsonParser parser, int row) {
        Map<String, Object> record = new LinkedHashMap<>();
        long length = 0;
        while (parser.nextToken() == JsonToken.PROPERTY_NAME) {
            String column = parser.currentName();
            if (parser.nextToken().isStructStart()) {
                throw Table.notAValue(column);
            }
            length += column.length() + parser.getStringLength();
            Table.requireLength(length, row);
            record.put(column, JSON.readValue(parser, Object.class));
            Table.requireColumns(record.size());
        }
        return record;
    }
}
