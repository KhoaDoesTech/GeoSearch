package com.geosearch.dataset.dto;

import com.geosearch.dataset.importer.PlaceImporter;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

@Schema(name = "DatasetChange", description = "What a change did, counted in rows. Rows that "
        + "share an id are one place with several names")
public record DatasetChangeResponse(
        @Schema(description = "Rows in memory after the change", example = "10010")
        int places,
        @Schema(description = "Rows with an id that was not there before", example = "10")
        int added,
        @Schema(description = "Rows that took the place of rows with the same id. Unchanged places are not counted, so "
                + "loading the same data again changes nothing", example = "2")
        int replaced,
        @Schema(description = "Rows that are gone", example = "0")
        int removed,
        @Schema(description = "Rows of the input that could not be used", example = "1")
        int skipped,
        @Schema(description = "The first skipped rows with the reason")
        List<PlaceImporter.Skipped> skippedRows,
        @Schema(nullable = true, description = "When the places last changed, which is not now when nothing changed",
                example = "2026-12-28T03:15:00Z")
        Instant updatedAt) {
}
