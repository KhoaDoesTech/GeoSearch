package com.geosearch.info.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "Info", description = "What this server is and what is set up on it")
public record InfoResponse(
        @Schema(description = "Version of GeoSearch", example = "0.2.0")
        String version,
        @Schema(description = "Whether a VietMap key is set. Without one only your own places are searched",
                example = "true")
        boolean vietmapEnabled,
        @Schema(description = "Whether changing data needs the header `X-API-Key`", example = "true")
        boolean adminKeyRequired,
        @Schema(description = "Whether the API reference is at `/scalar` and its description at `/openapi`",
                example = "true")
        boolean apiDocsEnabled) {
}
