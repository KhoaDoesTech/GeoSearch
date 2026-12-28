package com.geosearch.search.dto;

import com.geosearch.geography.model.Boundary;
import com.geosearch.place.model.PlaceInfo;
import com.geosearch.search.model.SearchResult;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(description = "The same place with the administrative units of the other side of the 2025 merger")
public record PlaceVariant(
        @Schema(nullable = true, description = "Id of the place in its `source`", example = "HM-00001")
        String refId,
        @Schema(nullable = true, description = "Distance from `focus` in km. Null without a focus", example = "0.42")
        Double distance,
        @Schema(description = "Address with these units", example = "197 Trần Phú, Phường Chợ Quán, Thành phố Hồ Chí Minh")
        String address,
        @Schema(description = "Name of the place", example = "Nhà Thuốc Hoa Mai Trần Phú")
        String name,
        @Schema(description = "Name and address in one line",
                example = "Nhà Thuốc Hoa Mai Trần Phú, 197 Trần Phú, Phường Chợ Quán, Thành phố Hồ Chí Minh")
        String display,
        @Schema(description = "Units of this address, the smallest first")
        List<Boundary> boundaries,
        @Schema(description = "VietMap categories")
        List<String> categories,
        @Schema(description = "Entrances of large places, from VietMap")
        List<PlaceInfo.EntryPoint> entryPoints) {

    static PlaceVariant of(SearchResult result, PlaceInfo info) {
        return info == null ? null : new PlaceVariant(result.refIdOf(info), info.distance(), info.address(),
                info.name(), info.display(), info.boundaries(), info.categories(), info.entryPoints());
    }
}
