package com.geosearch.search.dto;

import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * The query parameters of both search APIs: those of VietMap Autocomplete v4, without the API key which stays on the
 * server, and those of the hybrid search. Everything is text here so that every mistake gets its own message, see
 * {@code SearchQueryFactory}.
 */
public record SearchParameters(
        @Parameter(name = "text", description = "What the user typed: a name, an address or a part of one. Accents are "
                + "optional, and short forms such as `q5` and `tphcm` find your places, by the file `synonyms.txt` of "
                + "the server. VietMap gets the text as it was typed. At most 200 characters",
                required = true, example = "tran phu", schema = @Schema(maxLength = 200))
        String text,
        @Parameter(name = "focus", description = "Location of the user as `lat,lng`, in Vietnam also `lng,lat`. "
                + "Nearer places rank higher",
                example = "10.7769,106.7009")
        String focus,
        @Parameter(name = "display_type", description = "Address format: `1` units after the 2025 merger, `2` units "
                + "before it, `3` as typed (VietMap) and as in your data (default), `5` new with old in `data_old`, "
                + "`6` old with new in `data_new`",
                schema = @Schema(allowableValues = {"1", "2", "3", "5", "6"}, defaultValue = "3"))
        String displayType,
        @Parameter(name = "cityId", description = "Only places of this VietMap province id. Without `admin_new`, "
                + "an id that exists before and after the merger is a new one",
                schema = @Schema(type = "integer", minimum = "1"))
        String cityId,
        @Parameter(name = "distId", description = "Only places of this VietMap district id. Districts only exist "
                + "before the merger",
                schema = @Schema(type = "integer", minimum = "1"))
        String distId,
        @Parameter(name = "wardId", description = "Only places of this VietMap ward id, old or new",
                schema = @Schema(type = "integer", minimum = "1"))
        String wardId,
        @Parameter(name = "circle_center", description = "Only places inside a circle around this `lat,lng`, "
                + "in Vietnam also `lng,lat`")
        String circleCenter,
        @Parameter(name = "circle_radius", description = "Radius of the circle in meters. Needed with "
                + "`circle_center`",
                schema = @Schema(type = "integer", minimum = "1", maximum = "2000000"))
        String circleRadius,
        @Parameter(name = "cats", description = "VietMap category codes, comma separated. Only filter VietMap "
                + "results: when none of them fits, only your places are left")
        String cats,
        @Parameter(name = "layers", description = "VietMap layers, comma separated: `POI`, `ADDRESS`, `VILLAGE`, "
                + "`WARD`, `DIST`, `CITY`, `STREET`. Your places are `POI`")
        String layers,
        @Parameter(name = "admin_new", description = "Whether `cityId`, `distId` and `wardId` are ids after the 2025 "
                + "merger. Guessed from the ids when not sent",
                schema = @Schema(allowableValues = {"true", "false"}))
        String adminNew,
        @Parameter(name = "sources", description = "Where to search: `dataset` (your places), `vietmap` or both "
                + "(default), comma separated", example = "dataset,vietmap")
        String sources,
        @Parameter(name = "priority", description = "Preferred source, see `priority_mode`",
                schema = @Schema(allowableValues = {"dataset", "vietmap"}))
        String priority,
        @Parameter(name = "priority_mode", description = "`top` (default): all results of the preferred source "
                + "first. `tie`: only between equal scores. Your place that VietMap has too counts for both",
                schema = @Schema(allowableValues = {"top", "tie"}, defaultValue = "top"))
        String priorityMode,
        @Parameter(name = "limit", description = "Most results to return",
                schema = @Schema(type = "integer", minimum = "1", maximum = "100", defaultValue = "20"))
        String limit) {
}
