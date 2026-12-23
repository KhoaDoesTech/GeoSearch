package com.geosearch.place.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.geosearch.geography.model.Address;
import java.util.Map;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PlaceInfoTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Hoa Mai 36/B            | Đường DT719            | Hoa Mai 36/B, Đường DT719",
            "Hoa Mai                 | ''                     | Hoa Mai",
            "Hoa Mai                 | ' - '                  | Hoa Mai",
            "Hoa Mai 110 Trần Phú    | trần phú               | Hoa Mai 110 Trần Phú",
            "Hoa Mai 110 Trần Phú    | Trần Phú, Quận 5       | Hoa Mai 110 Trần Phú, Trần Phú, Quận 5",
            "Chợ Phượng              | Chợ Phượng, Hà Nội     | Chợ Phượng, Hà Nội",
            "Chợ Phượng              | Gần Chợ Phượng, Hà Nội | Chợ Phượng, Gần Chợ Phượng, Hà Nội"})
    void displayIsNameAndAddressWithoutRepeating(String name, String address, String display) {
        PlaceInfo info = DisplayType.AS_WRITTEN.describe(
                new Place("a", name, Address.of(address), new GeoPoint(10, 106), Map.of()), 1.5);

        assertThat(info.display()).isEqualTo(display);
        assertThat(info.name()).isEqualTo(name);
        assertThat(info.address()).isEqualTo(address);
        assertThat(info.distance()).isEqualTo(1.5);
    }
}
