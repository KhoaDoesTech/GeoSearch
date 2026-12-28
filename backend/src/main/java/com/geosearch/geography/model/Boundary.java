package com.geosearch.geography.model;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "An administrative unit in the format of VietMap")
public record Boundary(
        @Schema(description = "0 province or city, 1 district, 2 ward", example = "2") int type,
        @Schema(description = "VietMap id of the unit", example = "656652") int id,
        @Schema(description = "Name without its prefix", example = "4") String name,
        @Schema(description = "Kind of the unit", example = "Phường") String prefix,
        @Schema(description = "Prefix and name", example = "Phường 4") String fullName) {

    public static final int PROVINCE = 0;
    public static final int DISTRICT = 1;
    public static final int WARD = 2;
}
