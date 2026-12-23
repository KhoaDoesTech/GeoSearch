package com.geosearch.dataset.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

/** The places that are searched, kept in memory. */
@Schema(name = "DatasetStatus", description = "The places that are searched, kept in memory")
public record DatasetStatusResponse(
        @Schema(description = "Rows in memory. A place with several names has several rows", example = "10000")
        int places,
        @Schema(nullable = true, description = "When the places last changed, null before the first change")
        Instant updatedAt,
        @Schema(description = "Where changes made through the API are kept: a `database` table, a file on the "
                + "`server`, or only in `memory`, where a restart loses them",
                allowableValues = {"server", "database", "memory"})
        String storage,
        @Schema(description = "Whether the server has an import folder or a database, which can be read again")
        boolean hasSource,
        @Schema(description = "Names of the files of the import folder that are read in addition, in this order",
                example = "[\"places.xlsx\"]")
        List<String> files,
        @Schema(nullable = true, description = "When the files or database were last read, null before that "
                + "or without them")
        Instant syncedAt,
        @Schema(nullable = true, description = "Why the last read of the files or database failed, or that the "
                + "places saved on the server are damaged. Null when all is well")
        String syncError,
        @Schema(description = "Rows of the files or database that cannot be used, see the server log", example = "0")
        int skippedRows,
        @Schema(description = "Largest file or JSON body accepted, in bytes", example = "52428800")
        long maxFileSize) {
}
