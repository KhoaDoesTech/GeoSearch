package com.geosearch.common.io;

import com.geosearch.common.exception.ApiException;
import com.geosearch.common.exception.ErrorCode;
import java.util.LinkedHashMap;
import java.util.Map;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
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

    /** Reads one record after the other, so that the limits count before all of them are in memory. */
    @Override
    public Table read(byte[] content, Limits limits) {
        Table.Builder table = new Table.Builder(limits);
        try (JsonParser parser = JSON.createParser(content)) {
            boolean array = parser.nextToken() == JsonToken.START_ARRAY;
            while (array && parser.nextToken() == JsonToken.START_OBJECT) {
                table.add(record(parser, limits));
            }
            if (!array || parser.currentToken() != JsonToken.END_ARRAY || parser.nextToken() != null) {
                throw new ApiException(ErrorCode.INVALID_REQUEST, NOT_AN_ARRAY);
            }
        } catch (JacksonException e) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, NOT_AN_ARRAY, e);
        }
        return table.build();
    }

    /** Value by value, because one record can be the whole file. */
    private static Map<String, Object> record(JsonParser parser, Limits limits) {
        Map<String, Object> record = new LinkedHashMap<>();
        while (parser.nextToken() == JsonToken.PROPERTY_NAME) {
            String column = parser.currentName();
            if (parser.nextToken().isStructStart()) {
                throw Table.notAValue(column);
            }
            record.put(column, JSON.readValue(parser, Object.class));
            limits.check(0, record.size());
        }
        return record;
    }
}
