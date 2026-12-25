package com.geosearch.search.dto;

import com.geosearch.geography.model.Boundary;
import com.geosearch.place.model.PlaceInfo;
import com.geosearch.search.model.SearchResult;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.Map;

/** One place of the list, in the format of VietMap Autocomplete v4 plus where it comes from and your own columns. */
@Schema(name = "Place", description = "One place of the ranked list, in the format of VietMap Autocomplete v4")
public record PlaceResult(
        @Schema(description = "`dataset`: a place of your data. `vietmap`: a VietMap result")
        SearchResult.Source source,
        @Schema(nullable = true, description = "Id of your place, as in your data. Null for VietMap results",
                example = "HM-00001")
        String id,
        @Schema(nullable = true, description = "VietMap id for the VietMap Place API. Null for your own places without "
                + "a VietMap twin",
                example = "vm:ADDRESS:6B10DF")
        String refId,
        @Schema(nullable = true, description = "Distance from `focus` in km. VietMap measures it up to 9% longer than it is. "
                + "Null without a focus", example = "0.42")
        Double distance,
        @Schema(description = "Address in the format of `display_type`, empty when unknown",
                example = "197 Trần Phú, Phường 4, Quận 5, Thành phố Hồ Chí Minh")
        String address,
        @Schema(description = "Name of the place", example = "Nhà Thuốc Hoa Mai Trần Phú")
        String name,
        @Schema(description = "Name and address in one line, what to show to users",
                example = "Nhà Thuốc Hoa Mai Trần Phú, 197 Trần Phú, Phường 4, Quận 5, Thành phố Hồ Chí Minh")
        String display,
        @Schema(description = "Administrative units of the address, the smallest first")
        List<Boundary> boundaries,
        @Schema(description = "VietMap categories, empty for your own places that VietMap does not know")
        List<String> categories,
        @Schema(description = "Entrances of large places such as airports, from VietMap")
        List<PlaceInfo.EntryPoint> entryPoints,
        @Schema(nullable = true, description = "`display_type=5` only: the place with the units before the 2025 merger")
        PlaceVariant dataOld,
        @Schema(nullable = true, description = "`display_type=6` only: the place with the units after the 2025 merger")
        PlaceVariant dataNew,
        @Schema(nullable = true, description = "`lat,lng` of your own places. Null for VietMap results, which have "
                + "no coordinates",
                example = "10.757,106.676")
        String point,
        @Schema(nullable = true, description = "Every column of your row, as text. Null for VietMap results",
                example = "{\"Id\": \"HM-00001\", \"Name\": \"Nhà Thuốc Hoa Mai Trần Phú\", \"Phone\": \"028 0000 1234\"}")
        Map<String, String> payload) {

    public static PlaceResult of(SearchResult result) {
        PlaceInfo info = result.info();
        return new PlaceResult(result.source(), result.id(), info.refId(), info.distance(), info.address(), info.name(),
                info.display(), info.boundaries(), info.categories(), info.entryPoints(), PlaceVariant.of(info.dataOld()),
                PlaceVariant.of(info.dataNew()), result.point(), result.payload());
    }
}
