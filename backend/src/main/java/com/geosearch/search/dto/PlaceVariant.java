package com.geosearch.search.dto;

import com.geosearch.geography.model.Boundary;
import com.geosearch.place.model.PlaceInfo;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** The same place with the administrative units of the other side of the 2025 merger. */
@Schema(description = "The same place with the administrative units of the other side of the 2025 merger")
public record PlaceVariant(
        @Schema(nullable = true) String refId, @Schema(nullable = true) Double distance, String address, String name,
        String display, List<Boundary> boundaries, List<String> categories, List<PlaceInfo.EntryPoint> entryPoints) {

    static PlaceVariant of(PlaceInfo info) {
        return info == null ? null : new PlaceVariant(info.refId(), info.distance(), info.address(), info.name(),
                info.display(), info.boundaries(), info.categories(), info.entryPoints());
    }
}
