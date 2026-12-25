package com.geosearch.search.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.geosearch.geography.model.Address;
import com.geosearch.geography.model.AdminAreas;
import com.geosearch.geography.model.Boundary;
import com.geosearch.place.model.DisplayType;
import com.geosearch.place.model.GeoPoint;
import com.geosearch.place.model.Place;
import com.geosearch.place.model.PlaceInfo;
import com.geosearch.search.model.Score;
import com.geosearch.search.model.SearchResult.Ranked;
import com.geosearch.search.model.SearchResult;
import com.geosearch.search.service.DuplicateMerger.Line;
import com.geosearch.search.service.DuplicateMerger.Own;
import com.geosearch.support.SampleData;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** VietMap writes the street into the name, and only the ward and the province, sometimes the district, into the address. */
class DuplicateMergerTest {

    private static final Score SCORE = new Score(Score.MatchType.NAME, 1, new Score.Signals(1, 1, null, null, null));
    private static final Double NO_FOCUS = null;

    private static final String AREA = ", Phường 4, Quận 5, Thành phố Hồ Chí Minh";
    private static final String TRAN_PHU = "12 Trần Phú" + AREA;
    /** The ward of today for Phường 4, Quận 5. */
    private static final String CHO_QUAN = "Phường Chợ Quán, Thành phố Hồ Chí Minh";
    private static final String SAI_GON = "Phường Sài Gòn, Thành phố Hồ Chí Minh";
    private static final String BEN_THANH = "Phường Bến Thành, Thành phố Hồ Chí Minh";
    private static final String HAI_CHAU = "Phường Hải Châu, Thành phố Đà Nẵng";

    private static Own own(String id, String name, String address, Double distanceKm) {
        Address read = SampleData.DIRECTORY.read(address, null, null, null);
        Place place = new Place(id, name, read, new GeoPoint(10, 106), Map.of("Id", id));
        return new Own(new Ranked(SearchResult.dataset(place, distanceKm, DisplayType.AS_WRITTEN), SCORE), address,
                new Location(read.areas(), distanceKm), new PlaceReader(SampleData.DIRECTORY).ofDataset(place), List.of());
    }

    private static Own ofChain(String brand, Own own) {
        return new Own(own.ranked(), own.address(), own.location(), own.names(), List.of(PlaceName.of(brand)));
    }

    private static Line vietmap(String refId, String name, String address, Double distanceKm) {
        List<Boundary> units = SampleData.DIRECTORY.read(address, null, null, null).writtenUnits();
        AdminAreas areas = SampleData.DIRECTORY.areasOf(units);
        return new Line(new Ranked(SearchResult.vietmap(new PlaceInfo(refId, distanceKm, address, name, "", units,
                List.of(), List.of(), null, null)), SCORE), new Location(areas, distanceKm),
                new PlaceReader(SampleData.DIRECTORY).ofVietmap(name, areas));
    }

    /** Each result as its id or, for a place of the dataset with a VietMap twin, "id=refId". */
    private static List<String> merge(List<Own> dataset, List<Line> vietmap) {
        DuplicateMerger.Merged merged = DuplicateMerger.merge(dataset, vietmap);
        assertThat(merged.vietmap()).as("in the order of VietMap")
                .isEqualTo(vietmap.stream().map(Line::ranked).filter(merged.vietmap()::contains).toList());
        return Stream.concat(
                merged.dataset().stream().map(place -> place.ranked().result()).map(result -> result.payload().get("Id")
                        + (result.info().refId() == null ? "" : "=" + result.info().refId())),
                merged.vietmap().stream().map(ranked -> String.valueOf(ranked.result().info().refId()))).toList();
    }

    private static List<String> merge(Own own, Line... vietmap) {
        return merge(List.of(own), List.of(vietmap));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Hoa Mai               | HOA MAI", "Hoa Mai               | HoaMai",
            "Hoa Mai               | Hoa Mai Đường Trần Phú", "Hoa Mai          | Hoa Mai Trần Phú",
            "Hoa Mai               | Hoa Mai Đ. Trần Phú", "Hoa Mai             | HOA MAI DUONG TRAN PHU",
            "Hoa Mai               | Hoa Mai 12 Trần Phú",
            "Hoa Mai               | Hoa Mai-12 Trần Phú Đường Trần Phú",
            "Hoa Mai               | Hoa Mai Quận 5", "Hoa Mai                  | Hoa Mai Chợ Quán",
            "Hoa Mai Trần Phú      | Hoa Mai Đường Trần Phú", "Hoa Mai 12 Trần Phú | Hoa Mai",
            "Hoa Mai               | Cửa Hàng Hoa Mai", "Hoa Mai                | Hoa Mai Chi Nhánh Quận 5",
            "Hoa Mai               | Công Ty TNHH Một Thành Viên Hoa Mai Việt Nam",
            "Cửa hàng Hoa Mai      | Siêu Thị Hoa Mai",
            "Hoa Mai 21            | Hoa Mai 21 Đường Trần Phú",
            "Lo.op Mart            | Siêu Thị Loopmart Đường Trần Phú",
            "Bệnh viện Từ Dũ       | Tu Du Hospital", "BV Từ Dũ                | Bệnh Viện Từ Dũ",
            "CAFE PHUONG NAM       | Cà Phê Phương Nam", "Tạp Hóa Thủy         | Tạp Hoá Thuỷ",
            "Chợ Bến Thành         | Cho Ben Thanh", "Chợ Bên Thành           | Chợ Bến Thành",
            "Chợ Ben Thanh         | Chợ Bến Thành Đường Trần Phú", "TPBank      | TP Bank Đường Trần Phú",
            "12 Trần Phú           | 12 Đường Trần Phú",   "Nhà Thuốc Số 12    | Nhà Thuốc Số 12 Đường Trần Phú",
            "Hoa Mai CS2           | Hoa Mai Cơ Sở 2",     "CHXD số 08             | Cửa Hàng Xăng Dầu Số 8",
            "Mầm Non Hoa Mai 1     | Trường Mầm Non Hoa Mai 1 Đường Trần Phú",
            "Hoa Mai Quận 5        | Hoa Mai Chi Nhánh Quận 5 Đường Trần Phú",
            "Hoa Mai Coffee        | Cà Phê Hoa Mai",      "Mẹ và Bé               | Mẹ & Bé",
            "Hoa Mai Resort & Spa   | Hoa Mai Resort And Spa", "Hoa Mai +   | HoaMai+ Đường Trần Phú",
            "Bác Sĩ Hoa Mai         | Bác Sỹ Hoa Mai",     "Le Quy Don             | Lê Quí Đôn",
            "Kim Thanh             | Kim Thanh Phố Trần Phú", "Trường TH Hoa Mai   | Trường Tiểu Học Hoa Mai",
            "BV Phụ sản TW         | Bệnh Viện Phụ Sản Trung Ương", "Nha khoa Hoa Mai | Hoa Mai Dental",
            "BVĐK Hoa Mai          | Bệnh Viện Hoa Mai Đường Trần Phú",
            "Trung tâm thương mại Hoa Mai | Hoa Mai Đường Trần Phú", "Hoa Mai Choquan | Hoa Mai Đường Trần Phú",
            "Hoa Mai               | Hoa Mai Đường Trần Phú Phố Cổ Hà Nội", "Hoa Mai 02B | Hoa Mai 2B Đường Trần Phú",
            "Cty TNHH TM DV Hoa Mai | Công Ty TNHH Thương Mại Dịch Vụ Hoa Mai Đường Trần Phú",
            "CTCP SX XNK Hoa Mai   | Công Ty Cổ Phần Sản Xuất Xuất Nhập Khẩu Hoa Mai",
            "Cà Phê Thu Ý          | Cà Phê Thu Ý Đường Trần Phú",
            "Trường MN Hoa Mai     | Mầm Non Hoa Mai",     "BVĐK Hoa Mai           | Bệnh Viện Đa Khoa Hoa Mai",
            "CONG TY THUONG MAI VA DICH VU HOA MAI | Công Ty Thương Mại Và Dịch Vụ Hoa Mai Đường Trần Phú",
            "Me va Be Hoa Mai      | Mẹ & Bé Hoa Mai",     "Va xe Hoa Mai          | Vá Xe Hoa Mai Đường Trần Phú",
            "Hoa Mai               | Hoa Mai 12 Trần Phú P", "Hoa Mai              | Hoa Mai Trần Phú Q",
            "BHT Trần Phú          | Bách Hóa Tím Đường Trần Phú", "Thế Giới Đồ Chơi     | TGĐC 12 Trần Phú",
            "Bách Hóa Tím         | BHT",                 "NVHTN     | Nhà Văn Hóa Thanh Niên Đường Trần Phú",
            "Nhà Thuốc             | Nhà Thuốc 12 Trần Phú",
            "Hoa Mai               | Hoa Mai 12 Trần Phú Cư Xá Bắc Hải", "Hoa Mai  | Hoa Mai 12 Trần Phú Khu Phố 6",
            "UBND Phường 4 Quận 5  | Ủy Ban Nhân Dân Phường 4 Đường Trần Phú",
            "Công an Quận 5        | Công An Quận 5 Thành Phố Hồ Chí Minh",
            "Saomaibank PGD Trần Phú | Ngân Hàng Saomaibank Đường Trần Phú",
            "Hiệu thuốc Hoa Mai    | Nhà Thuốc Hoa Mai Đường Trần Phú", "Quầy thuốc Hoa Mai | Nhà Thuốc Hoa Mai",
            "Tiệm thuốc Hoa Mai    | Nhà Thuốc Hoa Mai",
            "HB24                  | Cửa Hàng Tiện Lợi HB24 Đường Trần Phú",
            "Chợ Quán              | Chợ Quán Đường Trần Phú", "Khách sạn Trần Phú | Khách Sạn Trần Phú Đường Trần Phú",
            "NT Hoa Mai            | Nhà Thuốc Hoa Mai Đường Trần Phú", "NH Hoa Mai         | Nhà Hàng Hoa Mai",
            "CC Hoa Mai            | Chung Cư Hoa Mai",    "TT Tiêm chủng Hoa Mai | Trung Tâm Tiêm Chủng Hoa Mai",
            "BV Hoa Mai - CS Trần Phú | Bệnh Viện Hoa Mai Cơ Sở Trần Phú",
            "S1.02 Hoa Mai         | Tòa S1.02 Hoa Mai Đường Trần Phú", "Hoa Mai - T8 | Tháp T8 Hoa Mai 12 Trần Phú",
            "BV Hoa Mai - Khoa Nhi | Khoa Nhi Bệnh Viện Hoa Mai Đường Trần Phú",
            "DNTN Xăng dầu Hoa Mai | Cửa Hàng Xăng Dầu Hoa Mai", "Bãi biển Hoa Mai | Bãi Tắm Hoa Mai",
            "SG001 - Hoa Mai Trần Phú | Hoa Mai Đường Trần Phú", "HN004 HOA MAI TRẦN PHÚ | Hoa Mai 12 Trần Phú",
            "PGD Hoa Mai Quận 5    | Ngân Hàng Hoa Mai Đường Trần Phú",
            "Sửa xe Hoa Mai        | Sửa Xe Máy Hoa Mai Đường Trần Phú", "Garage Hoa Mai | Gara Ô Tô Hoa Mai",
            "Mắt kính Hoa Mai      | Kính Mắt Hoa Mai Đường Trần Phú",
            "Bệnh viện 30/4        | Bệnh Viện 30/4 Đường Trần Phú", "Hoa Mai+  | Hoa Mai + Đường Trần Phú"})
    void aNameThatOnlyAddsWhereThePlaceIsIsTheSame(String name, String other) {
        assertThat(merge(own("c", name, TRAN_PHU, NO_FOCUS), vietmap("v", other, CHO_QUAN, NO_FOCUS)))
                .containsExactly("c=v");
        assertThat(merge(own("c", name, TRAN_PHU, 1.0), vietmap("v", other, CHO_QUAN, 1.1))).containsExactly("c=v");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Hoa Mai               | Hoa Mai 5", "Hoa Mai                  | Hoa Mai Cổng Sau",
            "Quán Cô Ba            | Quán Cơ Ba",          "C Hoa Mai    | Chợ Hoa Mai",
            "Nhà Hàng Hoa          | Nhà Hàng Hồng Oanh Anh",
            "BHT Trần Phú          | Bách Hóa Tím Kho Đường Trần Phú", "NT Hoa Mai | Nhà Trẻ Hoa Mai Đường Trần Phú",
            "Bệnh viện Hoa Mai     | Bệnh Viện Hoa Mai 12 Trần Phú Khu Cấp Cứu",
            "Hoa Mai               | Hoa Mai Đường Trần Phú Khu Phố 6",
            "UBND Phường 4 Quận 5  | UBND Phường Chợ Quán",  "Công an Quận 5 | Công An Thành Phố Hồ Chí Minh",
            "UBND Chợ Quán Quận 5  | UBND Quận 5",
            "PGD Chợ Hoa Mai       | Chợ Hoa Mai Đường Trần Phú",
            "Cửa hàng tiện lợi     | Cửa Hàng Tiện Lợi Đường Trần Phú",
            "Phòng giao dịch Quận 5 | Phòng Giao Dịch Trần Phú Đường Trần Phú",
            "Nhà Thuốc             | Nhà Thuốc Greenmed",
            "Hoa Mai               | Hoa Mai 12 Trần Phú X", "Hoa Mai                | Hoa Mai B", "Hoa Mai P | Hoa Mai",
            "Hoa Mai               | Trái Cây Hoa Mai", "Hoa Mãi               | Hoa Mái",
            "Hoa Mai               | Hoa Mai Phở Bò", "Tạp Hóa Thủy           | Tạp Hóa Thúy",
            "Hoa Mai               | Hoa Mai 14 Trần Phú", "Hoa Mai            | Trần Phú",
            "Hoa Mai HM012         | Hoa Mai", "Hoa Mai Cổng 1            | Hoa Mai Đường Trần Phú",
            "Trạm y tế Phường 4    | Trạm Y Tế Đường Trần Phú", "Phở Quận 5       | Phở Trần Phú Đường Trần Phú", "Villa Quận 5     | Villa Trần Phú Đường Trần Phú",
            "Trường TH Hoa Mai     | Trường THCS Hoa Mai", "Hoa Mai               | Mai Hoa", "Nhà Thuốc Minh Anh        | Nhà Thuốc Anh Minh",
            "Hoa Mai 5             | Hoa Mai Đường Trần Phú", "Hoa Mai Quận 5      | Hoa Mai 5",
            "Hoa Mai Sạp 12        | Hoa Mai Đường Trần Phú", "Vincom - Hoa Mai    | Vincom 12 Trần Phú",
            "UBND Quận 5           | Ủy Ban Nhân Dân Phường 4 Quận 5", "UBND Phường 4 Quận 5 | UBND Quận 5",
            "Hoa Mai               | Hoa Mai 12 Trần Phú Đường Lê Lợi", "Trần Phú        | Đường Trần Phú",
            "HOA MAI PHONG KHAM    | Hoa Mai Đường Trần Phú", "Tòa Nhà Quận 5   | Tòa Nhà Chợ Quán",
            "12 Trần Phú           | Đường Trần Phú", "12 Trần Phú            | 12/3 Trần Phú",
            "Hoa Mai               | Hoa Mai 3 Hẻm 12 Trần Phú", "Hoa Mai CS1          | Hoa Mai CS2",
            "Cửa Hàng Quận 5       | Công Ty Quận 5 Hoa Mai",
            "Hoa Mai 12/3          | Hoa Mai 123",        "CAFE TU AN             | Cà Phê Tuấn",
            "Hoa Mai               | Nhà Thuốc Hoa Mai Đường Trần Phú",
            "Khách sạn Quận 5      | Khách Sạn Trần Phú Đường Trần Phú",
            "Trường THPT Quận 5    | Trường THPT Trần Phú", "Sửa Xe Vá Vỏ Minh    | Sửa Xe Vỏ Minh",
            "Nhà Hàng Biển         | Nhà Hàng Phố Biển",  "Hoa Mai                | Nhà Thuốc Hoa Mai",
            "Bệnh Viện Hoa Mai     | Nhà Thuốc Bệnh Viện Hoa Mai Đường Trần Phú",
            "Hải Sản Biển          | Hải Sản Phố Biển",   "Hoa Mai+                | Hoa Mai Đường Trần Phú",
            "Hoa Mai               | Hoa Mai + Đường Trần Phú", "Bệnh viện 30/4 | Bệnh Viện 30 Đường Trần Phú",
            "Phòng khám Quận 5     | Phòng Khám Trần Phú Đường Trần Phú",
            "Trường THCS-THPT Quận 5 | Trường THCS Và THPT Trần Phú Đường Trần Phú",
            "Trường THCS và THPT Quận 5 | Trường THCS Và THPT Trần Phú Đường Trần Phú",
            "Homestay and Villa Quận 5  | Homestay And Villa Trần Phú Đường Trần Phú", "Xe Hoa Mai | Vá Xe Hoa Mai",
            "Ngân hàng Hoa Mai     | Siêu Thị Hoa Mai",   "Hoa Mai Tower          | Công Ty Hoa Mai",
            "Chợ Hoa Mai           | Khách Sạn Chợ Hoa Mai Đường Trần Phú",
            "SG001 Hoa Mai         | Hoa Mai Đường Trần Phú", "A1203 Hoa Mai Tower   | Hoa Mai Tower Đường Trần Phú",
            "Hoa Mai CN Quận 5     | Hoa Mai Phòng Giao Dịch Quận 5",
            "PGD Hoa Mai           | Hoa Mai Chi Nhánh Quận 5 Đường Trần Phú",
            "PGD Landmark 81       | Landmark 81 Đường Trần Phú", "Chi nhánh Bitexco | Bitexco Đường Trần Phú",
            "Tạp Hóa Trần Phú      | Tạp Hóa Đường Trần Phú", "Tòa Án Hoa Mai         | Hoa Mai Đường Trần Phú",
            "Hoa Mai - Kho         | Hoa Mai Đường Trần Phú", "Hoa Mai              | Hoa Mai Cổng Trường Trần Phú",
            "Hoa Mai               | HOA MAI CONG SAU TRAN PHU",
            "Tiệm vàng Quận 5      | Tiệm Vàng Trần Phú Đường Trần Phú", "Karaoke Quận 5 | Karaoke Trần Phú Đường Trần Phú"})
    void aNameWithSomethingElseIsAnotherPlace(String name, String other) {
        for (Double distance : Arrays.asList(NO_FOCUS, 1.0)) {
            assertThat(merge(own("c", name, TRAN_PHU, distance), vietmap("v", other, CHO_QUAN, distance)))
                    .containsExactly("c", "v");
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"Chợ Hoa Mai Đường Trần Phú | c=v", "Chợ Hoa Mai Cổng Trần Phú | c v",
            "Chợ Hoa Mai-Cổng Trần Phú | c v", "Chợ Hoa Mai Đại Trần Phú | c v"})
    void aGateIsNoKindOfStreetForAnAddressWithoutAccents(String other, String ids) {
        assertThat(merge(own("c", "cho hoa mai", "12 tran phu, phuong 4, quan 5, tphcm", NO_FOCUS),
                vietmap("v", other, CHO_QUAN, NO_FOCUS))).containsExactly(ids.split(" "));
    }

    /** Without a focus only the same street joins them. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "285 Cách Mạng Tháng 8                | Đường Cách Mạng Tháng Tám",
            "285 CMT8                             | Đường Cách Mạng Tháng 8",
            "285 Đường Ba Tháng Hai               | Đường 3 Tháng 2", "285 3/2           | Đường 3 Tháng 2",
            "285/7 Đ. 3/2                         | Đường 3 Tháng 2", "3 Tháng 2         | Đường 3/2",
            "3/2 Trần Phú                         | Đường Trần Phú",
            "Số 12 Ngõ 5 Trần Phú                 | Đường Trần Phú",
            "Số 12, đường Trần Phú                | 12 Trần Phú", "Số nhà 12 Trần Phú  | 12 Đường Trần Phú",
            "Tầng 1, 12 Trần Phú                  | Đường Trần Phú",
            "12 Trần Phú Phường 4                 | Đường Trần Phú",
            "135 - 137 Nguyễn Huệ                 | 135 Đường Nguyễn Huệ",
            "72 Lê Thánh Tôn và 45A Lý Tự Trọng   | Đường Lý Tự Trọng",
            "72 Le Thanh Ton va 45A Ly Tu Trong   | Đường Lý Tự Trọng",
            "Goc Tran Phu va Le Loi               | Đường Trần Phú",
            "12 Dương Bá Trạc                     | Đường Dương Bá Trạc",
            "12 Thăng Long                        | Đường Thăng Long", "12 Đường Số 5    | Đường Số 5",
            "120 QL1A                             | Quốc Lộ 1A", "120 TL.10             | Tỉnh Lộ 10",
            "120 HL 2                             | Hương Lộ 2", "120 ĐT 743            | Đường Tỉnh 743",
            "120 ĐT 10                            | Tỉnh Lộ 10", "120 Quốc lộ 1         | Quốc Lộ 1A",
            "Lô 5 Đường Trần Phú                  | Đường Trần Phú", "SN 45 Trần Phú    | 45 Trần Phú",
            "Km 12 Quốc lộ 13                     | Quốc Lộ 13", "Hoa Mai Plaza 910A Trần Phú | Đường Trần Phú",
            "2 Bis Trần Phú                       | 2Bis Trần Phú", "127 A Trần Phú     | 127A Đường Trần Phú",
            "12 Y Jút                             | Đường Y Jút", "45 Ô Chợ Dừa         | Đường Ô Chợ Dừa",
            "35 P. Tràng Tiền                     | Phố Tràng Tiền", "35 Tràng Tiền      | 35 P. Tràng Tiền",
            "51 Ngõ 99 Chu Huy Mân                | 51 Ng. 99 P. Chu Huy Mân",
            "45 Trần Phú (góc Lê Lợi)             | Đường Trần Phú", "45 Trần Phú góc Lê Lợi | Đường Trần Phú",
            "Góc Trần Phú và Lê Lợi               | Đường Trần Phú",
            "88 Đường số 7 KDC Him Lam            | Đường Số 7", "Thôn 2              | Đường Trần Phú",
            "KP3                                  | Đường Trần Phú", "Ấp 3A             | Đường Trần Phú",
            "KCN Tân Tạo                          | Đường Số 7",     "Chợ An Đông       | Đường Trần Phú",
            "Km5 Đại lộ Lê Nin                    | Đại Lộ Lê Nin",  "ĐL Hùng Vương    | Đường Hùng Vương",
            "45 ĐL Lê Nin                         | Đại Lộ Lê Nin",  "Km19+800 QL51     | Quốc Lộ 51",
            "04B Trần Phú                         | 4B Trần Phú", "12 Đ.04               | Đường 4",
            "12 Pasteur                           | Pasteur",
            "12 QL 01A                            | Quốc Lộ 1",
            "Xa lộ Hà Nội                         | Xa Lộ Hà Nội",
            "1 Công xã Paris                      | Công Trường Công Xã Paris",
            "1 Công xã Paris                      | Đường Công Trường Công Xã Paris",
            "431 HVT                              | Đường Hoàng Văn Thụ",
            "K72/15 Trần Phú                      | 15 Kiệt 72 Trần Phú",
            "Số 15, kiệt 72, Trần Phú             | 15 Kiệt 72 Trần Phú",
            "8 ngách 167/12 Trần Phú              | 8 Ngách 12 Ngõ 167 Phố Trần Phú",
            "Phố Huế                              | Phố Huế",
            "3 Tháng 2 nối dài                    | Đường 3 Tháng 2 Nối Dài",
            "12 Duong Ba Trac                     | Đường Dương Bá Trạc", "25 PHO DUC CHINH | Đường Phó Đức Chính",
            "So 12, duong Tran Phu                | 12 Đường Trần Phú",   "12 Đường D2      | 12 Đ. D2",
            "12 D2                                | 12 D2 P"})
    void oneStreetIsWrittenInManyWays(String street, String other) {
        assertThat(merge(own("c", "Hoa Mai", street + AREA, NO_FOCUS), vietmap("v", "Hoa Mai " + other, CHO_QUAN,
                NO_FOCUS))).containsExactly("c=v");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Hoàng Diệu                           | Đường Hoàng Diệu 2", "Đường số 45         | Đường Số 7",
            "Hẻm 45 Đường số 7                    | Đường Số 45",         "Lô 5 Đường số 3     | Đường Số 5",
            "12 Xóm Chiếu                         | Đường Đoàn Văn Bơ",   "12 Chợ Lớn          | Đường Số 7",
            "45 Trần Phú (góc Lê Lợi)             | Đường Lê Lợi", "25 Hàng Dầu        | Phố Hàng Đậu",
            "12 Duong Ba Trac                     | Đường Dương Quảng Hàm", "12 D2              | 12 D5"})
    void anotherStreetIsAnotherPlace(String street, String other) {
        assertThat(merge(own("c", "Hoa Mai", street + AREA, NO_FOCUS), vietmap("v", "Hoa Mai " + other, CHO_QUAN,
                NO_FOCUS))).containsExactly("c", "v");
    }

    /** A unit without its kind can be a street too, so it says nothing against another one. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "can tho                    | c=v", "Cần Thơ      | c=v", "An Hòa, Ninh Kiều, Cần Thơ | c=v",
            "Phường An Hòa, Ninh Kiều, Cần Thơ | c=v", "Lê Lợi, Ninh Kiều, Cần Thơ | c v",
            "12 An Hòa, Ninh Kiều, Cần Thơ | c v", "Tân An, Ninh Kiều, Cần Thơ | c v", "Ô Môn, Cần Thơ | c v"})
    void anAddressCanBeOnlyUnits(String address, String expected) {
        assertThat(merge(own("c", "Hoa Mai", address, 1.0), vietmap("v", "Hoa Mai Đường Cách Mạng Tháng 8",
                "Phường Cái Khế, Thành phố Cần Thơ", 1.0))).containsExactly(expected.split(" "));
    }

    /** Shops in a building or an estate are named after it, and their list has it in the address. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Hoa Mai            | Vinhomes Grand Park, 12 Trần Phú     | Hoa Mai Vinhomes Grand Park Đường Trần Phú | c=v",
            "Hoa Mai            | Tầng 2 Vincom Center Đồng Khởi, 12 Trần Phú | Hoa Mai Vincom Center Đồng Khởi | c=v",
            "Hoa Mai            | Tầng trệt Vincom Center Đồng Khởi, 12 Trần Phú | Hoa Mai Vincom Center Đồng Khởi | c=v",
            "Cửa hàng Landmark 81 | Landmark 81, 12 Trần Phú          | Landmark 81 Đường Trần Phú    | c v",
            "Cửa hàng Landmark 81 | Landmark 81, 12 Trần Phú          | Cửa Hàng Landmark 81          | c=v",
            "Hoa Mai            | Bitexco Financial Tower, 12 Trần Phú | Hoa Mai Bitexco Financial Tower Đường Trần Phú | c=v",
            "S1.02              | Vinhomes Grand Park, 12 Trần Phú     | Tòa S1.02 Vinhomes Grand Park | c=v",
            "S1.02 Ocean Park   | KĐT Vinhomes Ocean Park              | Tòa S1.02 Vinhomes Ocean Park | c=v",
            "Hoa Mai Smart City | Tòa S1.03, Vinhomes Smart City       | Hoa Mai Vinhomes Smart City   | c=v",
            "Hoa Mai Smart City | Vinhomes Smart City                  | Hoa Mai Vinhomes Grand Park   | c v",
            "S1.02              | Vinhomes Grand Park, 12 Trần Phú     | Tòa S1.03 Vinhomes Grand Park | c v",
            "Hoa Mai            | Vinhomes Grand Park, 12 Trần Phú     | Hoa Mai Vinhomes Central Park | c v",
            "Hoa Mai T3         | 159 XLHN                             | Hoa Mai Tháp T3 Xa Lộ Hà Nội  | c=v"})
    void theEstateOfAnAddressCanBeInTheName(String name, String address, String line, String expected) {
        assertThat(merge(own("c", name, address + ", Phường 4, Quận 5, Thành phố Hồ Chí Minh", 1.0),
                vietmap("v", line, CHO_QUAN, 1.0))).containsExactly(expected.split(" "));
    }

    /** "Hoa Mai (tầng 2)" is on its street, but another street has another Hoa Mai. */
    @Test
    void aRemarkInBracketsIsNoPartOfTheName() {
        Line there = vietmap("v", "Hoa Mai Đường Trần Phú", CHO_QUAN, 1.0);
        for (String name : List.of("Hoa Mai (tầng 2)", "Hoa Mai (Japanese Restaurant)", "(NEW) Hoa Mai")) {
            assertThat(merge(own("c", name, TRAN_PHU, 1.0), there)).as(name).containsExactly("c=v");
            assertThat(merge(own("c", name, "", 1.0), there)).as(name).containsExactly("c", "v");
        }
        assertThat(merge(List.of(own("a", "Hoa Mai (kho)", TRAN_PHU, 1.0), own("b", "Hoa Mai", TRAN_PHU, 1.0)),
                List.of(there))).containsExactly("a", "b=v");
    }

    /** "Cầu Giấy" can be the ward, unless VietMap has the place on a street of this name. */
    @Test
    void aStreetNamedLikeItsWardIsAStreet() {
        String area = "Phường Cầu Giấy, Thành phố Hà Nội";
        Own hotel = own("c", "Khách Sạn Sao Mai", "Cầu Giấy, Quận Cầu Giấy, Thành phố Hà Nội", NO_FOCUS);
        Line other = vietmap("v1", "Khách Sạn Sao Mai Phố Hàng Bông", area, NO_FOCUS);

        assertThat(merge(hotel, other)).containsExactly("c=v1");
        assertThat(merge(hotel, other, vietmap("v2", "Khách Sạn Sao Mai Đường Cầu Giấy", area, NO_FOCUS)))
                .containsExactly("c=v2", "v1");
    }

    @Test
    void theSameHouseInAnotherResidentialAreaIsAnotherPlace() {
        String area = "Xã Bình Hưng, Thành phố Hồ Chí Minh";
        assertThat(merge(own("c", "ZenMart+", "12 Đường Số 3, KDC Trung Sơn, " + area, NO_FOCUS),
                vietmap("v1", "ZenMart+ 12 Đường Số 3 Khu Dân Cư Him Lam", area, NO_FOCUS),
                vietmap("v2", "ZenMart+ 12 Đường Số 3 Khu Dân Cư Trung Sơn", area, NO_FOCUS)))
                .containsExactly("c=v2", "v1");
    }

    @Test
    void aPlaceCanBeNamedByItsAddress() {
        Own own = own("c", "72/15 Trần Phú", "72/15 Trần Phú" + AREA, NO_FOCUS);
        assertThat(merge(own, vietmap("v", "15 Hẻm 72 Trần Phú", CHO_QUAN, NO_FOCUS))).containsExactly("c=v");
        assertThat(merge(own, vietmap("v", "16 Hẻm 72 Trần Phú", CHO_QUAN, NO_FOCUS))).containsExactly("c", "v");
    }

    @Test
    void aStreetWithTheNameOfItsWardOrPlaceIsStillAStreet() {
        String address = "Lê Lợi, Phường Bến Thành, Quận 1, TP.HCM";
        assertThat(merge(own("c", "Chợ Bến Thành", address, NO_FOCUS),
                vietmap("v", "Chợ Bến Thành Đường Lê Lợi", BEN_THANH, NO_FOCUS))).containsExactly("c=v");
        assertThat(merge(own("c", "Chợ Đồng Xuân", "Đồng Xuân, Phường Đồng Xuân, Quận Hoàn Kiếm, Hà Nội", NO_FOCUS),
                vietmap("v", "Chợ Đồng Xuân Phố Đồng Xuân", "Phường Hoàn Kiếm, Thành phố Hà Nội", NO_FOCUS)))
                .containsExactly("c=v");
        assertThat(merge(own("c", "Nhà hát Thành phố", "7 Công trường Lam Sơn, Phường Bến Nghé, Quận 1, TP.HCM",
                NO_FOCUS), vietmap("v", "Nhà Hát Thành Phố Hồ Chí Minh Công Trường Lam Sơn", SAI_GON, NO_FOCUS)))
                .containsExactly("c=v");
    }

    @Test
    void theNumberOfABranchIsNotItsStreet() {
        for (String street : List.of("Đường số 5", "15 Đường số 5", "Số 5, ngõ 12, Láng Hạ")) {
            for (String branch : List.of("Mầm Non Hoa Mai 5", "Mầm Non Hoa Mai Số 5")) {
                assertThat(merge(own("c", "Mầm Non Hoa Mai", street + AREA, NO_FOCUS),
                        vietmap("v", branch, CHO_QUAN, NO_FOCUS))).as(street).containsExactly("c", "v");
            }
        }
        assertThat(merge(own("c", "Minh Phát 1", "1200 Quốc lộ 1A" + AREA, NO_FOCUS),
                vietmap("1", "Minh Phát Quốc Lộ 1A", CHO_QUAN, NO_FOCUS),
                vietmap("2", "Minh Phát Đường Lê Văn Khương", BEN_THANH, NO_FOCUS))).containsExactly("c", "1", "2");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Tầng 3 Tòa B5                  | Hoa Mai Tầng 3 Tòa B5",
            "Thửa Đất 90 Bản Đồ 31 QL13      | Hoa Mai Thửa Đất 90 Bản Đồ 31 Quốc Lộ 13",
            "Tầng trệt Vincom Đồng Khởi, 72 Lê Thánh Tôn | Hoa Mai Vincom Đồng Khởi Đường Lê Thánh Tôn"})
    void vietmapWritesAPartOfTheAddressIntoTheName(String address, String name) {
        for (Double distance : Arrays.asList(NO_FOCUS, 1.0)) {
            assertThat(merge(own("c", "Hoa Mai", address + AREA, distance), vietmap("v", name, CHO_QUAN, distance)))
                    .containsExactly("c=v");
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Tầng 3 Tòa B5             | Hoa Mai Tầng 3 Tòa B6", "285/7 Lê Lợi | Hoa Mai 7 Lê Lợi",
            "Đối diện Bệnh viện Từ Dũ   | Hoa Mai Bệnh Viện Từ Dũ",
            "15 Lê Lai cạnh Chợ Bến Thành | Hoa Mai Chợ Bến Thành",
            "Tầng trệt Vincom Đồng Khởi | Hoa Mai Đồng Khởi",      "Số 5 Trần Phú | Hoa Mai Số 5"})
    void anotherPartOfAnAddressIsAnotherPlace(String address, String name) {
        for (Double distance : Arrays.asList(NO_FOCUS, 1.0)) {
            assertThat(merge(own("c", "Hoa Mai", address + AREA, distance), vietmap("v", name, CHO_QUAN, distance)))
                    .containsExactly("c", "v");
        }
    }

    /** Many addresses begin with the part of the building or of the market. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Bệnh viện Hoa Mai - Khoa Nhi     | Khoa Nhi, 12 Trần Phú",
            "Trường THCS Hoa Mai - Cơ sở 2    | Cơ sở 2, 12 Trần Phú",
            "Chợ Hoa Mai - Sạp 1037           | Sạp 1037, Chợ Hoa Mai", "Chợ Hoa Mai Kiot 12 | Kiot số 12, Trần Phú",
            "Chợ Hoa Mai - Sạp 1037 Dãy C     | Sạp 1037 Dãy C, 12 Trần Phú",
            "Bệnh viện Hoa Mai - Khoa Nhi Tòa B2 | Khoa Nhi Tòa B2, 12 Trần Phú"})
    void aPartOfAPlaceIsNotThePlaceAlsoWhenItsAddressNamesThePartToo(String name, String address) {
        String place = name.replaceFirst(" (- Khoa|- Cơ sở|- Sạp|Kiot).*", "");
        for (Double distance : Arrays.asList(NO_FOCUS, 1.0)) {
            assertThat(merge(own("c", name, address + AREA, distance), vietmap("v", place, CHO_QUAN, distance),
                    vietmap("w", place, BEN_THANH, 3.0))).containsExactly("c", "v", "w");
        }
        assertThat(merge(own("c", place, address + AREA, NO_FOCUS), vietmap("v", place, CHO_QUAN, NO_FOCUS)))
                .containsExactly("c=v");
    }

    @Test
    void theNameOfThePlaceAndTheCountryAreNoStreets() {
        for (String address : List.of("Chợ Bến Thành, Phường Bến Thành, Quận 1, TP.HCM", "Việt Nam")) {
            assertThat(merge(own("c", "Chợ Bến Thành", address, 1.0),
                    vietmap("v", "Chợ Bến Thành Đường Lê Lợi", BEN_THANH, 1.0))).as(address).containsExactly("c=v");
        }
    }

    /** One such place must not stop a search. */
    @Test
    void namesAndAddressesCanBeAnything() {
        List<String> texts = List.of("", "-", ".", "?", "Số nhà", "Số", "Đường", "Phố", "Hẻm 12", "12", "12/", "/3", "0",
                "K72/15", "3/2", "Q.5", "P.", "TP.HCM", "Việt Nam", "\u0301", "\uD83D\uDE00", "\uD83D", "Hoa Mai",
                "Số nhà, Phường 4, Quận 5, TP.HCM", "-, Phường 4, Quận 5, TP.HCM", "Đường, Phố, Hẻm", "NTMK", TRAN_PHU,
                "DUONG T\u0130NH 10");
        AdminAreas unknownUnits = SampleData.DIRECTORY.areasOf(List.of(new Boundary(Boundary.WARD, 7, "", "", ""),
                new Boundary(Boundary.PROVINCE, 99, "", "", "")));
        List<Line> lines = texts.stream().map(text -> vietmap(text, text, CHO_QUAN, 1.0))
                .flatMap(line -> Stream.of(line, new Line(line.ranked(), new Location(unknownUnits, 1.0), line.read())))
                .toList();
        for (String name : texts) {
            for (String address : texts) {
                List<Own> dataset = List.of(own("c", name, address, NO_FOCUS), own("d", "Hoa Mai", address, 1.0));
                DuplicateMerger.Merged merged = DuplicateMerger.merge(dataset, lines);
                assertThat(merged.dataset()).as("%s | %s", name, address).hasSize(2);
                assertThat(lines).extracting(Line::ranked).containsAll(merged.vietmap());
            }
        }
    }

    @Test
    void namesAndAddressesCanBeVeryLong() {
        String name = "Hoa Mai ".repeat(62).strip();
        String address = "12" + "/3".repeat(5_000) + ", Trần Phú" + AREA;
        assertThat(merge(own("c", name, address, 1.0), vietmap("v", name + " Đường Trần Phú", CHO_QUAN, 1.0)))
                .containsExactly("c=v");
    }

    @Test
    void theWardOrTheDistanceHasToAgree() {
        Own own = own("c", "Hoa Mai", TRAN_PHU, 1.0);
        assertThat(merge(own, vietmap("v", "Hoa Mai", CHO_QUAN, 1.15))).containsExactly("c=v");
        assertThat(merge(own, vietmap("v", "Hoa Mai", CHO_QUAN, 1.3))).as("too far").containsExactly("c", "v");
        assertThat(merge(own, vietmap("v", "Hoa Mai", BEN_THANH, 1.0))).as("another ward").containsExactly("c", "v");
        assertThat(merge(own, vietmap("v", "Hoa Mai", CHO_QUAN, NO_FOCUS))).containsExactly("c=v");
        assertThat(merge(own, vietmap("v", "Hoa Mai", "Phường 4, Quận 5, Thành phố Hồ Chí Minh", 1.0)))
                .as("VietMap has some wards of before the merger").containsExactly("c=v");
        assertThat(merge(own, vietmap("v", "Hoa Mai Đường Trần Phú", "Phường Hải Châu, Thành phố Đà Nẵng", 1.0)))
                .as("another city").containsExactly("c", "v");
    }

    @Test
    void farFromTheFocusAnotherPlaceIsOftenAsFarAway() {
        assertThat(merge(own("c", "Hoa Mai", TRAN_PHU, 500.0), vietmap("v", "Hoa Mai", CHO_QUAN, 500.1)))
                .containsExactly("c=v");
        assertThat(merge(own("c", "Hoa Mai", TRAN_PHU, 500.0), vietmap("v", "Hoa Mai", CHO_QUAN, 501.0)))
                .containsExactly("c", "v");
        assertThat(merge(own("c", "Hoa Mai", TRAN_PHU, 500.0), vietmap("v", "Hoa Mai Đường Trần Phú", BEN_THANH, 500.1)))
                .as("then the wards tell more").containsExactly("c", "v");
        assertThat(merge(own("c", "Hoa Mai", "", 500.0), vietmap("v", "Hoa Mai", CHO_QUAN, 500.1)))
                .as("any shop with this name").containsExactly("c", "v");
    }

    /** "Sao Mai Trần Phú" says where it is, as a street does. */
    @Test
    void theLabelOfAShopTellsMoreThanItsBrand() {
        Own shop = ofChain("Nhà Thuốc Sao Mai", own("c", "Nhà Thuốc Sao Mai Trần Phú", "", 500.0));

        assertThat(merge(shop, vietmap("v", "Nhà Thuốc Abc Sao Mai Trần Phú P", CHO_QUAN, 500.1)))
                .containsExactly("c=v");
        assertThat(merge(shop, vietmap("v", "Nhà Thuốc Abc Sao Mai Trần Phú P", CHO_QUAN, 501.0)))
                .containsExactly("c", "v");
        assertThat(merge(own("c", "Nhà Thuốc Sao Mai", "", 500.0),
                vietmap("v", "Nhà Thuốc Sao Mai", CHO_QUAN, 500.1))).containsExactly("c", "v");
        assertThat(merge(ofChain("Nhà Thuốc Sao Mai", own("c", "Nhà Thuốc Sao Mai Trần Phú", "Khu phố 3", NO_FOCUS)),
                vietmap("v", "Nhà Thuốc Sao Mai Trần Phú", CHO_QUAN, NO_FOCUS))).containsExactly("c", "v");
    }

    @Test
    void theWardsAlongAStreetAreOftenConfused() {
        String address = "120 Lê Duẩn, Phường Cửa Nam, Quận Hoàn Kiếm, Hà Nội";
        String ward = "Phường Văn Miếu-Quốc Tử Giám, Thành phố Hà Nội";
        assertThat(merge(own("c", "Ga Hà Nội", address, 1.42), vietmap("v", "Ga Hà Nội Đường Lê Duẩn", ward, 1.45)))
                .containsExactly("c=v");
        assertThat(merge(own("c", "Ga Hà Nội", address, NO_FOCUS),
                vietmap("v", "Ga Hà Nội Đường Lê Duẩn", ward, NO_FOCUS))).containsExactly("c", "v");
        assertThat(merge(own("c", "Ga Hà Nội", address, NO_FOCUS),
                vietmap("v", "Ga Hà Nội 120 Đường Lê Duẩn", ward, NO_FOCUS))).as("120 Lê Duẩn can be in many wards")
                .containsExactly("c", "v");
    }

    /** The same distance from the focus can be in the opposite direction. */
    @Test
    void aNewShopDoesNotReplaceTheOneOnTheNextStreet() {
        for (Double distance : Arrays.asList(NO_FOCUS, 1.0)) {
            assertThat(merge(own("c", "Hoa Mai", "18 Tôn Đức Thắng, Phường Bến Nghé, Quận 1, TP.HCM", distance),
                    vietmap("v", "Hoa Mai Đường Nguyễn Huệ", SAI_GON, distance))).containsExactly("c", "v");
        }
    }

    @Test
    void anAddressWithoutAStreetDoesNotTellShopsOnTwoStreetsApart() {
        Line one = vietmap("1", "Orbit K Đường Bùi Viện", BEN_THANH, NO_FOCUS);
        Line two = vietmap("2", "Orbit K Đường Đỗ Quang Đẩu", BEN_THANH, NO_FOCUS);
        String address = "Phường Phạm Ngũ Lão, Quận 1, TP.HCM";
        assertThat(merge(own("c", "Orbit K", address, NO_FOCUS), one)).containsExactly("c=1");
        assertThat(merge(own("c", "Orbit K", address, NO_FOCUS), one, two)).containsExactly("c", "1", "2");
    }

    @Test
    void withoutAStreetInTheAddressTheOneOfVietmapIsLeftOut() {
        String address = "Phường 4, Quận 5, TP.HCM";
        assertThat(merge(own("c", "Nhà Thuốc Kim Thanh", address, 1.0),
                vietmap("v", "Nhà Thuốc Kim Thanh Phố Trần Phú", CHO_QUAN, 1.0))).containsExactly("c=v");
        assertThat(merge(own("c", "Nhà Hàng Hồng Thành", address, 1.0),
                vietmap("v", "Nhà Hàng Hồng Thành Phố Trần Phú", CHO_QUAN, 1.0))).containsExactly("c=v");
        assertThat(merge(own("c", "Thư Viện", address, 1.0),
                vietmap("v", "Thư Viện Thành Phố Trẻ", CHO_QUAN, 1.0))).containsExactly("c", "v");
    }

    @Test
    void anAddressCanLackTheNameOfAStreetOrWard() {
        for (String address : List.of("Đại lộ, Phường 4, Quận 5, TP.HCM", "Phường, Phường 4, Quận 5, TP.HCM")) {
            assertThat(merge(own("c", "Hoa Mai", address, 1.0), vietmap("v", "Hoa Mai Đường Trần Phú", CHO_QUAN, 1.0)))
                    .containsExactly("c=v");
        }
    }

    @Test
    void theAddressCanBeInTheNameOnly() {
        for (Double distance : Arrays.asList(NO_FOCUS, 1.0)) {
            Own shop = own("c", "Hoa Mai 120 Trần Phú", "Phường 4, Quận 5, TP.HCM", distance);
            assertThat(merge(shop, vietmap("v", "Hoa Mai Đường Trần Phú", CHO_QUAN, distance))).containsExactly("c=v");
            assertThat(merge(own("c", "Hoa Mai 5 Trần Phú", TRAN_PHU, distance),
                    vietmap("v", "Hoa Mai Đường Trần Phú", CHO_QUAN, distance))).as("a branch at another house")
                    .containsExactly("c", "v");
            assertThat(merge(shop, vietmap("v", "Hoa Mai 122 Trần Phú P", CHO_QUAN, distance)))
                    .containsExactly("c", "v");
            assertThat(merge(shop, vietmap("v", "Hoa Mai", CHO_QUAN, distance))).as("a room in it?")
                    .containsExactly("c", "v");
            assertThat(merge(own("c", "Hoa Mai Trần Phú", "Phường 4, Quận 5, TP.HCM", distance),
                    vietmap("v", "Hoa Mai 120 Trần Phú P", CHO_QUAN, distance),
                    vietmap("w", "Hoa Mai 45 Trần Phú P", CHO_QUAN, distance))).containsExactly("c", "v", "w");
        }
    }

    @Test
    void aPlaceIsFoundByEachOfItsNames() {
        Line line = vietmap("v", "Chợ Bà Chiểu Đường Trần Phú", CHO_QUAN, NO_FOCUS);
        assertThat(merge(named("Chợ Gia Định"), line)).containsExactly("c", "v");
        assertThat(merge(named("Chợ Gia Định", "Chợ Bà Chiểu"), line)).containsExactly("c=v");
        assertThat(merge(named("Chợ Bà Chiểu CBC012", "Chợ Bà Chiểu"), line)).as("the clearest one")
                .containsExactly("c=v");
    }

    private static Own named(String... names) {
        List<Own> rows = Stream.of(names).map(name -> own("c", name, TRAN_PHU, NO_FOCUS)).toList();
        return new Own(rows.getFirst().ranked(), rows.getFirst().address(), rows.getFirst().location(),
                rows.stream().flatMap(row -> row.names().stream()).toList(), List.of());
    }

    /** VietMap lists a market once for each of its streets and gates, but a shop only once. */
    @Test
    void onlyALandmarkIsListedSeveralTimes() {
        Line[] lines = {vietmap("v1", "%s Đường Trần Phú", CHO_QUAN, NO_FOCUS),
                vietmap("v2", "%s Đường Trần Phú", CHO_QUAN, NO_FOCUS), vietmap("v3", "%s Đường Lê Lợi", SAI_GON, NO_FOCUS)};
        for (String landmark : List.of("Chợ Hoa Mai", "Bệnh viện Hoa Mai", "Benh vien Hoa Mai", "Ga Hoa Mai")) {
            assertThat(mergeAll(landmark, lines)).as(landmark).containsExactly("c=v1", "v3");
        }
        for (String shop : List.of("Gà Hoa Mai", "Hoa Mai", "Bến xe buýt Hoa Mai", "Khách sạn Hoa Mai", "Hoa Mai Market",
                "Cho thuê xe Hoa Mai", "Trường Hoa Mai")) {
            assertThat(mergeAll(shop, lines)).as(shop).containsExactly("c=v1", "v2", "v3");
        }
        assertThat(mergeAll("Hoa Mai", lines[0], lines[1], vietmap("v3", "Tòa Nhà %s Đường Nguyễn Du", SAI_GON, NO_FOCUS)))
                .as("a brand with a building").containsExactly("c=v1", "v2", "v3");
        assertThat(mergeAll("Hoa Mai", lines[0], lines[1])).as("both on its street").containsExactly("c=v1", "v2");
        assertThat(mergeAll("Hoa Mai", lines[0], vietmap("v2", "%s", CHO_QUAN, NO_FOCUS)))
                .as("with and without the street").containsExactly("c=v1");
        assertThat(mergeAll("Hoa Mai", vietmap("v1", "%s 12 Đường Trần Phú", CHO_QUAN, NO_FOCUS),
                vietmap("v2", "%s - 12 Trần Phú", CHO_QUAN, NO_FOCUS), lines[2]))
                .as("both at its house").containsExactly("c=v1", "v3");
        assertThat(merge(own("c", "Hoa Mai", TRAN_PHU, 1.0), vietmap("v1", "Hoa Mai Đường Trần Phú", CHO_QUAN, 1.0),
                vietmap("v2", "Hoa Mai", CHO_QUAN, 1.0), vietmap("v3", "Hoa Mai", BEN_THANH, 3.0)))
                .as("a chain").containsExactly("c=v1", "v2", "v3");
    }

    /** "Cơ sở 2" is a whole place, a "Khoa Nhi" is only a part of one. */
    @Test
    void aBranchOnTheStreetIsThePlaceOfVietmap() {
        Line line = vietmap("v", "Trường Đại Học Hoa Mai Đường Trần Phú", CHO_QUAN, NO_FOCUS);
        for (String branch : List.of("CS1", "Cơ sở 2", "- CS Chợ Quán", "- Chi nhánh 3", "CN An Đông",
                "PGD An Đông")) {
            assertThat(merge(own("c", "ĐH Hoa Mai " + branch, TRAN_PHU, NO_FOCUS), line)).as(branch)
                    .containsExactly("c=v");
            assertThat(merge(own("c", "ĐH Hoa Mai " + branch, "12 Lê Lợi" + AREA, NO_FOCUS), line)).as(branch)
                    .containsExactly("c", "v");
        }
        assertThat(merge(List.of(own("c", "ĐH Hoa Mai CS1", TRAN_PHU, NO_FOCUS),
                own("d", "ĐH Hoa Mai CS2", "45 Trần Phú" + AREA, NO_FOCUS)), List.of(line))).as("which one?")
                .containsExactly("c", "d", "v");
        assertThat(merge(own("c", "ĐH Hoa Mai - Khoa Nhi", TRAN_PHU, NO_FOCUS), line)).containsExactly("c", "v");
        for (String school : List.of("Trường THCS Hoa Mai", "THCS Hoa Mai")) {
            assertThat(merge(own("c", school + " - Nhà thi đấu", "Nhà thi đấu, " + TRAN_PHU, NO_FOCUS),
                    vietmap("v", "Trường THCS Hoa Mai Đường Trần Phú", CHO_QUAN, NO_FOCUS)))
                    .as("the \"cơ sở\" of %s", school).containsExactly("c", "v");
        }
    }

    /** Another shop of a chain says nothing about the line with the whole name of this one. */
    @Test
    void aShopOfAChainIsKnownByItsWholeName() {
        for (String address : List.of(TRAN_PHU, "Phường 4, Quận 5, Thành phố Hồ Chí Minh")) {
            Own shop = ofChain("Hoa Mai", own("c", "Hoa Mai Bến Bình Đông", address, NO_FOCUS));
            Line line = vietmap("v1", "Hoa Mai Bến Bình Đông", CHO_QUAN, NO_FOCUS);
            assertThat(merge(shop, line, vietmap("v2", "Hoa Mai Đường Lê Lợi", SAI_GON, NO_FOCUS))).as(address)
                    .containsExactly("c=v1", "v2");
            assertThat(merge(shop, vietmap("v1", "Hoa Mai", CHO_QUAN, NO_FOCUS),
                    vietmap("v2", "Hoa Mai Đường Lê Lợi", SAI_GON, NO_FOCUS))).as("only the brand")
                    .containsExactly("c", "v1", "v2");
        }
    }

    @Test
    void anAddressWithoutCommasCanHaveAUnitInItsStreet() {
        assertThat(merge(own("c", "Bưu điện Hoa Mai", "2 Công Xã Paris P. Bến Nghé Q.1 TP.HCM", NO_FOCUS),
                vietmap("v", "Bưu Điện Hoa Mai Công Trường Công Xã Paris", SAI_GON, NO_FOCUS))).containsExactly("c=v");
    }

    @Test
    void aStreetCanHaveAnyName() {
        String address = "45 Hùng Vương, Phường Hải Châu 1, Quận Hải Châu, Đà Nẵng";
        for (String street : List.of("Hải Phòng", "Thủ Khoa Huân", "Cửa Đại", "Lê Lợi")) {
            assertThat(merge(own("c", "Hoa Mai", address, NO_FOCUS), vietmap("v1", "Hoa Mai", HAI_CHAU, NO_FOCUS),
                    vietmap("v2", "Hoa Mai Đường " + street, HAI_CHAU, NO_FOCUS),
                    vietmap("v3", "Hoa Mai Đường Bạch Đằng", HAI_CHAU, NO_FOCUS))).as(street)
                    .containsExactly("c", "v1", "v2", "v3");
        }
    }

    @Test
    void streetsAtTheSameDistanceAreThoseAroundOnePlace() {
        Own own = own("c", "Hoa Mai", "Quận 5, TP.HCM", 1.0);
        assertThat(merge(own, vietmap("v1", "Hoa Mai Đường Trần Phú", CHO_QUAN, 1.0),
                vietmap("v2", "Hoa Mai Đường An Dương Vương", CHO_QUAN, 1.05))).containsExactly("c=v1");
        assertThat(merge(own, vietmap("v1", "Hoa Mai Đường Trần Phú", CHO_QUAN, 1.0),
                vietmap("v2", "Hoa Mai Đường An Dương Vương", CHO_QUAN, 1.5))).containsExactly("c", "v1", "v2");
    }

    @Test
    void ofAShopWithLinesOnTwoOtherStreetsNoneIsJoined() {
        Line line = vietmap("v1", "%s", CHO_QUAN, NO_FOCUS);
        Line[] streets = {line, vietmap("v2", "%s Đường Lê Lợi", CHO_QUAN, NO_FOCUS),
                vietmap("v3", "%s Đường Lý Tự Trọng", CHO_QUAN, NO_FOCUS)};
        assertThat(mergeAll("Hoa Mai", streets)).containsExactly("c", "v1", "v2", "v3");
        assertThat(mergeAll("Hoa Mai", streets[0], streets[1])).containsExactly("c=v1", "v2");
        assertThat(mergeAll("Chợ Hoa Mai", streets)).containsExactly("c=v1", "v2", "v3");
    }

    /** The one of the country is not that of the city, but a brand can have the country in its name. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Nhà hát Kịch Hà Nội              | Nhà Hát Kịch Việt Nam              | c, v",
            "Nhà hát Kịch Việt Nam            | Nhà Hát Kịch Hà Nội                | c, v",
            "Bảo hiểm Xã hội Việt Nam         | Bảo Hiểm Xã Hội Thành Phố Hà Nội   | c, v",
            "Orbit K                         | Orbit K Việt Nam                  | c=v",
            "Công ty Hoa Mai Vietnam          | Công Ty Hoa Mai                    | c=v",
            "Mailan Vina VN                  | Mailan Vina                       | c=v",
            "Công ty Orbit VN                 | Công Ty Orbit Việt Nam             | c=v"})
    void theCountryIsAnotherPlaceThanItsCity(String own, String vietmap, String expected) {
        assertThat(merge(own("c", own, "42 Tràng Tiền, P. Tràng Tiền, Q. Hoàn Kiếm, Hà Nội", 1.0),
                vietmap("v", vietmap + " Phố Tràng Tiền", "Phường Cửa Nam, Thành phố Hà Nội", 1.0)))
                .containsExactly(expected.split(", "));
    }

    @Test
    void aCityWithoutItsProvinceIsNotAnotherCity() {
        Line daNang = vietmap("v", "Moonlake Coffee Đường Trần Phú", "Phường Hải Châu, Thành phố Đà Nẵng", NO_FOCUS);
        Line nhaTrang = vietmap("w", "Moonlake Coffee Đường Trần Phú", "Phường Nha Trang, Tỉnh Khánh Hòa", NO_FOCUS);

        assertThat(merge(own("c", "Moonlake Coffee", "45 Trần Phú, Nha Trang", NO_FOCUS), daNang, nhaTrang))
                .containsExactly("c=w", "v");
    }

    @Test
    void aShopAtALandmarkIsNotTheLandmark() {
        for (String shop : List.of("Cửa hàng Chợ Hoa Mai", "Siêu thị Bến xe Hoa Mai", "Chi nhánh Ga Hoa Mai",
                "CN Ga Hoa Mai")) {
            String landmark = shop.replaceFirst("Cửa hàng |Siêu thị |Chi nhánh |CN ", "");
            assertThat(merge(own("c", shop, TRAN_PHU, 1.0), vietmap("v", landmark + " Đường Trần Phú", CHO_QUAN, 1.0)))
                    .as(shop).containsExactly("c", "v");
            assertThat(merge(own("c", landmark, TRAN_PHU, 1.0), vietmap("v", shop + " Đường Trần Phú", CHO_QUAN, 1.0)))
                    .as("at " + landmark).containsExactly("c", "v");
        }
        assertThat(merge(own("c", "Cửa hàng Hoa Mai", TRAN_PHU, 1.0),
                vietmap("v", "Hoa Mai Đường Trần Phú", CHO_QUAN, 1.0))).containsExactly("c=v");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Chi nhánh Quận 5        | Quận 5             | Quận 5, Thành phố Hồ Chí Minh",
            "CN Q5                   | Quận 5             | Quận 5, Thành phố Hồ Chí Minh",
            "Công ty TNHH Phường 4   | Phường 4           | Phường 4, Quận 5, Thành phố Hồ Chí Minh",
            "Trung tâm Chợ Quán      | Phường Chợ Quán    | Phường Chợ Quán, Thành phố Hồ Chí Minh",
            "Cửa hàng TP.HCM         | Thành phố Hồ Chí Minh | Thành phố Hồ Chí Minh",
            "Chi nhánh đường Trần Phú | Đường Trần Phú    | Phường Chợ Quán, Thành phố Hồ Chí Minh"})
    void aShopNamedAfterItsDistrictOrStreetIsNotThatDistrictOrStreet(String name, String area, String address) {
        assertThat(merge(own("c", name, TRAN_PHU, NO_FOCUS), vietmap("v", area, address, NO_FOCUS)))
                .containsExactly("c", "v");
        assertThat(merge(own("c", name, TRAN_PHU, 1.0), vietmap("v", area, address, 1.0))).containsExactly("c", "v");
        assertThat(merge(own("c", area, TRAN_PHU, NO_FOCUS), vietmap("v", area, address, NO_FOCUS)))
                .as("an own place that is nothing else").containsExactly("c=v");
        assertThat(merge(own("c", "Hoa Mai", TRAN_PHU, NO_FOCUS), vietmap("v", area + " - Hoa Mai", address, NO_FOCUS)))
                .as("more than its area").containsExactly("c=v");
    }

    @Test
    void aBuildingInTheAddressIsNoStreet() {
        for (String name : List.of("Vincom Đồng Khởi", "Landmark 81", "Saigon Centre")) {
            assertThat(merge(own("c", "Trung tâm thương mại " + name, name + ", " + TRAN_PHU, NO_FOCUS),
                    vietmap("v", name, CHO_QUAN, NO_FOCUS))).as(name).containsExactly("c=v");
        }
    }

    @Test
    void aPartOfAPlaceWithoutAStreetIsNotThePlace() {
        for (String part : List.of("Tòa S5.03", "Khoa Cấp cứu", "Kiosk 5")) {
            assertThat(merge(own("c", "Hoa Mai - " + part, part + AREA, NO_FOCUS),
                    vietmap("v", "Hoa Mai", CHO_QUAN, NO_FOCUS))).as(part).containsExactly("c", "v");
            assertThat(merge(own("c", "Hoa Mai - " + part, part + ", 12 Trần Phú" + AREA, NO_FOCUS),
                    vietmap("v", "Hoa Mai Đường Trần Phú", CHO_QUAN, NO_FOCUS))).as(part).containsExactly("c", "v");
        }
        assertThat(merge(own("c", "Hoa Mai Trần Phú", "Trần Phú" + AREA, NO_FOCUS),
                vietmap("v", "Hoa Mai Trần Phú", CHO_QUAN, NO_FOCUS), vietmap("w", "Hoa Mai Lê Lợi", CHO_QUAN, NO_FOCUS),
                vietmap("x", "Hoa Mai Đường Trần Phú", SAI_GON, NO_FOCUS))).as("a street").containsExactly("c=v", "w", "x");
    }

    private static List<String> mergeAll(String name, Line... lines) {
        return merge(own("c", name, TRAN_PHU, NO_FOCUS), Arrays.stream(lines).map(line -> vietmap(
                line.ranked().result().info().refId(), line.ranked().result().info().name().formatted(name),
                line.ranked().result().info().address(), NO_FOCUS)).toArray(Line[]::new));
    }

    @Test
    void aNewShopWithoutAStreetDoesNotReplaceTheOneAtTheSameDistance() {
        assertThat(merge(own("c", "Orbit K", "Quận 1, TP.HCM", 1.0),
                vietmap("1", "Orbit K Đường Nguyễn Huệ", SAI_GON, 1.05),
                vietmap("2", "Orbit K Đường Bùi Viện", BEN_THANH, 1.9))).containsExactly("c", "1", "2");
        assertThat(merge(own("c", "Chợ Hàn", "TP.HCM", 1.0), vietmap("1", "Chợ Hàn Đường Trần Phú", SAI_GON, 1.05),
                vietmap("2", "Chợ Hàn Đường Bạch Đằng", SAI_GON, 1.1))).as("one place between two streets")
                .containsExactly("c=1");
    }

    /** Phường Đa Kao is in Phường Sài Gòn and Phường Tân Định now. */
    @Test
    void aWardThatWasSplitIsInOneOfItsNewWards() {
        for (Double distance : Arrays.asList(NO_FOCUS, 300.0)) {
            Own own = own("c", "Hoa Mai", "20 Nguyễn Đình Chiểu, Phường Đa Kao, Quận 1, TP.HCM", distance);
            for (String name : List.of("Hoa Mai", "Hoa Mai Đường Nguyễn Đình Chiểu")) {
                assertThat(merge(own, vietmap("v", name, "Phường Tân Định, TP.HCM", distance))).containsExactly("c=v");
                assertThat(merge(own, vietmap("v", name, "Phường Cầu Ông Lãnh, TP.HCM", distance)))
                        .containsExactly("c", "v");
            }
        }
    }

    @Test
    void placesInTwoWardsOfBeforeTheMergerAreTwo() {
        Own own = own("c", "Hoa Mai", "Tỉnh lộ 8, Xã Tân Thông Hội, Huyện Củ Chi, TP.HCM", NO_FOCUS);
        for (String name : List.of("Hoa Mai", "Hoa Mai Tỉnh Lộ 8")) {
            assertThat(merge(own, vietmap("v", name, "Xã Phước Vĩnh An, Huyện Củ Chi, TP.HCM", NO_FOCUS)))
                    .as("both are in Xã Củ Chi now").containsExactly("c", "v");
            for (String ward : List.of("Xã Củ Chi, TP.HCM", "Xã Tân Thông Hội, Huyện Củ Chi, TP.HCM")) {
                assertThat(merge(own, vietmap("v", name, ward, NO_FOCUS))).as(ward).containsExactly("c=v");
            }
        }
    }

    @Test
    void placesInTwoProvincesOfBeforeTheMergerAreTwo() {
        for (String address : List.of("KCN Sóng Thần, Bình Dương", "12 Lê Lợi, Tỉnh Bình Dương")) {
            assertThat(merge(own("c", "Hoa Mai", address, NO_FOCUS), vietmap("v", "Hoa Mai", BEN_THANH, NO_FOCUS)))
                    .containsExactly("c", "v");
            assertThat(merge(own("c", "Hoa Mai", address, NO_FOCUS), vietmap("v", "Hoa Mai", "Phường Dĩ An, TP.HCM",
                    NO_FOCUS))).containsExactly("c=v");
        }
        assertThat(merge(own("c", "Hoa Mai", "12 Lê Lợi, TP.HCM", NO_FOCUS), vietmap("v", "Hoa Mai", "Phường Dĩ An, TP.HCM",
                NO_FOCUS))).as("the city of today").containsExactly("c=v");
    }

    @Test
    void anotherAccentIsAnotherUnit() {
        assertThat(merge(own("c", "Nhà thuốc Minh", "45 Lê Lợi, Phường Vĩnh Ninh, TP. Huế, Thừa Thiên Huế", NO_FOCUS),
                vietmap("v", "Nhà Thuốc Minh Huệ Đường Lê Lợi", "Phường Thuận Hóa, Thành phố Huế", NO_FOCUS)))
                .containsExactly("c", "v");
        for (String unit : List.of("Huế", "Hue")) {
            assertThat(merge(own("c", "Nhà thuốc Minh", "45 Lê Lợi, Phường Vĩnh Ninh, TP. Huế, Thừa Thiên Huế", NO_FOCUS),
                    vietmap("v", "Nhà Thuốc Minh " + unit + " Đường Lê Lợi", "Phường Thuận Hóa, Thành phố Huế", NO_FOCUS)))
                    .containsExactly("c=v");
        }
    }

    @Test
    void anUnknownWardIsNoProblemWhileVietmapKnowsOnlyOne() {
        Line there = vietmap("v", "Bệnh Viện Chợ Rẫy Đường Nguyễn Chí Thanh", "Phường Chợ Lớn, TP.HCM", NO_FOCUS);
        Line elsewhere = vietmap("w", "Bệnh Viện Chợ Rẫy", "Xã Bình Chánh, TP.HCM", NO_FOCUS);
        for (String address : List.of("201B Nguyễn Chí Thanh", "201B Nguyễn Chí Thanh, TP.HCM", "Quận 5", "TP.HCM")) {
            assertThat(merge(own("c", "Bệnh viện Chợ Rẫy", address, NO_FOCUS), there)).as(address)
                    .containsExactly("c=v");
        }
        assertThat(merge(own("c", "Bệnh viện Chợ Rẫy", "", NO_FOCUS), there)).as("it can be in any city")
                .containsExactly("c", "v");
        assertThat(merge(own("c", "Bệnh viện Chợ Rẫy", "201B Nguyễn Chí Thanh", NO_FOCUS), there, elsewhere))
                .as("only one on this street").containsExactly("c=v", "w");
        assertThat(merge(own("c", "Bệnh viện Chợ Rẫy", "TP.HCM", NO_FOCUS), there, elsewhere))
                .containsExactly("c", "v", "w");
        assertThat(merge(own("c", "Bệnh viện Chợ Rẫy", "Nguyễn Chí Thanh, Quận 5, TP.HCM", NO_FOCUS), there,
                vietmap("w", "Bệnh Viện Chợ Rẫy Đường Nguyễn Chí Thanh", "Xã Bình Chánh, TP.HCM", NO_FOCUS)))
                .as("only one in this district").containsExactly("c=v", "w");
    }

    @Test
    void theKindOfTheDistrictCanBeLeftOut() {
        Own own = own("c", "Phở Hoa Mai Bờ Hồ", "61 Đinh Tiên Hoàng, Hoàn Kiếm, Hà Nội", NO_FOCUS);

        assertThat(merge(own, vietmap("v", "Phở Hoa Mai Bờ Hồ", "Phường Hà Đông, Thành phố Hà Nội", NO_FOCUS)))
                .containsExactly("c", "v");
        assertThat(merge(own, vietmap("v", "Phở Hoa Mai Bờ Hồ", "Phường Hoàn Kiếm, Thành phố Hà Nội", NO_FOCUS)))
                .containsExactly("c=v");
    }

    /** The wards of today in these lines were made from wards of several districts. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "45 Hai Bà Trưng, Quận 3, TP.HCM         | Hoa Mai                | Phường Bình Phú, Thành phố Hồ Chí Minh | c v",
            "45 Trần Phú, Quận Hà Đông, Hà Nội       | Hoa Mai Phố Trần Phú   | Phường Ba Đình, Thành phố Hà Nội       | c v",
            "191 Bà Triệu, Quận Hai Bà Trưng, Hà Nội | Hoa Mai Phố Bà Triệu   | Phường Hai Bà Trưng, Thành phố Hà Nội  | c=v",
            "45 Lê Lợi, Phường Bến Nghé, TP.HCM      | Hoa Mai Đường Lê Lợi   | Phường Hạnh Thông, Thành phố Hồ Chí Minh | c v",
            "45 Lê Lợi, Phường Bến Nghé, TP.HCM      | Hoa Mai Đường Lê Lợi   | Phường Sài Gòn, Thành phố Hồ Chí Minh  | c=v"})
    void aWardOfTodayIsNotInADistrictItHasNoPartOf(String address, String name, String ward, String expected) {
        assertThat(merge(own("c", "Hoa Mai", address, NO_FOCUS), vietmap("v", name, ward, NO_FOCUS)))
                .containsExactly(expected.split(" "));
    }

    @Test
    void theDistrictIsEnoughToTellTwoPlacesApart() {
        String goVap = "Phường 4, Quận Gò Vấp, Thành phố Hồ Chí Minh";
        for (String address : List.of("12 Lê Lợi, Quận 1, TP.HCM", "12 Lê Lợi, Q.1", "12 Lê Lợi, Phường Hiệp Phú, Quận 9")) {
            for (String name : List.of("Hoa Mai Đường Lê Lợi", "Hoa Mai 12 Lê Lợi")) {
                assertThat(merge(own("c", "Hoa Mai", address, NO_FOCUS), vietmap("v", name, goVap, NO_FOCUS)))
                        .as(address).containsExactly("c", "v");
            }
        }
    }

    @Test
    void ofAChainOnlyTheShopItselfIsJoined() {
        String address = "18 Tôn Đức Thắng, Phường Bến Nghé, Quận 1, TP.HCM";
        List<Line> none = List.of(vietmap("1", "Orbit K", SAI_GON, NO_FOCUS),
                vietmap("2", "Orbit K Đường Tôn Đức Thắng", SAI_GON, NO_FOCUS),
                vietmap("3", "Orbit K Đường Nguyễn Huệ", SAI_GON, NO_FOCUS),
                vietmap("4", "Orbit K", BEN_THANH, NO_FOCUS));
        assertThat(merge(List.of(own("c", "Orbit K", address, NO_FOCUS)), none)).containsExactly("c=2", "1", "3", "4");
        assertThat(merge(List.of(own("c", "Orbit K", address, NO_FOCUS)), List.of(none.get(0), none.get(3))))
                .as("many shops can be in one ward").containsExactly("c", "1", "4");

        assertThat(merge(own("c", "Orbit K", address, 0.75), vietmap("1", "Orbit K", SAI_GON, 0.9),
                vietmap("2", "Orbit K", SAI_GON, 0.76), vietmap("3", "Orbit K Đường Nguyễn Huệ", SAI_GON, 0.75),
                vietmap("4", "Orbit K Đường Tôn Đức Thắng", BEN_THANH, 2.0))).containsExactly("c=2", "1", "3", "4");
    }

    /** The shops along a street are in several wards, and the focus can be between two of them. */
    @Test
    void ofAChainOnAStreetTheWardHasToAgreeToo() {
        String address = "700 Trần Hưng Đạo, Phường 2, Quận 5, TP.HCM";
        Line there = vietmap("1", "Orbit K Đường Trần Hưng Đạo", "Phường Cầu Ông Lãnh, TP.HCM", 1.05);
        Line elsewhere = vietmap("2", "Orbit K Đường Bùi Viện", BEN_THANH, 1.54);
        assertThat(merge(own("c", "Orbit K", address, 1.0), there, elsewhere)).containsExactly("c", "1", "2");
        assertThat(merge(own("c", "Orbit K", address, 1.0), there)).containsExactly("c=1");
    }

    @Test
    void ofAChainOneOwnShopIsOneLine() {
        Line one = vietmap("1", "Orbit K Đường Bùi Viện", BEN_THANH, NO_FOCUS);
        Line two = vietmap("2", "Orbit K Đường Bùi Viện", BEN_THANH, NO_FOCUS);
        Line elsewhere = vietmap("3", "Orbit K Đường Nguyễn Huệ", SAI_GON, NO_FOCUS);
        assertThat(merge(own("c", "Orbit K", "1 Bùi Viện, Phường Phạm Ngũ Lão, Quận 1, TP.HCM", NO_FOCUS), one, two,
                elsewhere)).containsExactly("c=1", "2", "3");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Nhà Thuốc Sao Mai            | Nhà Thuốc Abc Sao Mai",
            "Nhà Thuốc Sao Mai 12 Trần Phú | Nhà Thuốc Abc Sao Mai",
            "Công Ty Cổ Phần Sao Mai      | Công Ty Abc Sao Mai",
            "Nhà Thuốc Greenmed             | Nhà Thuốc Abc Greenmed"})
    void oneSourceCanNameTheCompanyOfAChain(String name, String other) {
        for (Double distance : Arrays.asList(NO_FOCUS, 1.0)) {
            for (String street : List.of(" Đường Lê Lợi", "")) {
                assertThat(merge(own("c", name, TRAN_PHU, distance),
                        vietmap("v1", other + " Đường Trần Phú", CHO_QUAN, distance),
                        vietmap("v2", other + street, SAI_GON, distance == null ? null : 3.0)))
                        .containsExactly("c=v1", "v2");
            }
        }
    }

    @Test
    void theOwnShopsTellThatItIsAChainToo() {
        Own shop = own("c", "Nhà Thuốc Sao Mai TDP 7", "", 1.0);
        Line line = vietmap("v", "Nhà Thuốc Abc Sao Mai TDP 7", CHO_QUAN, 1.0);

        assertThat(merge(shop, line)).as("nothing tells").containsExactly("c", "v");
        assertThat(merge(ofChain("Nhà Thuốc Sao Mai", shop), line)).containsExactly("c=v");
        assertThat(merge(ofChain("Nhà Thuốc ABC Sao Mai", own("c", "Nhà Thuốc ABC Sao Mai", TRAN_PHU, 1.0)),
                vietmap("v", "Nhà Thuốc Sao Mai Đường Trần Phú", CHO_QUAN, 1.0))).containsExactly("c=v");
    }

    /** "Khách Sạn Landmark 81" is not the tower, but a brand is the same shop with its kind and without. */
    @Test
    void theKindOfAChainCanBeLeftOut() {
        for (List<String> names : List.of(List.of("Greenmed", "Nhà Thuốc Greenmed"), List.of("Nhà Thuốc Greenmed", "Greenmed"))) {
            Own shop = own("c", names.getFirst() + " Trần Phú", TRAN_PHU, 1.0);
            Line line = vietmap("v1", names.getLast() + " Đường Trần Phú", CHO_QUAN, 1.0);

            assertThat(merge(shop, line)).as("nothing tells").containsExactly("c", "v1");
            assertThat(merge(ofChain(names.getFirst(), shop), line)).containsExactly("c=v1");
            assertThat(merge(shop, line, vietmap("v2", names.getLast() + " Đường Lê Lợi", SAI_GON, 3.0)))
                    .containsExactly("c=v1", "v2");
        }
        assertThat(merge(own("c", "Thanh Tâm", TRAN_PHU, 1.0), vietmap("v1", "Shop Thanh Tâm Đường Trần Phú", CHO_QUAN, 1.0),
                vietmap("v2", "Shop Thanh Tâm Đường Lê Lợi", SAI_GON, 3.0))).as("a common name")
                .containsExactly("c", "v1", "v2");
        assertThat(merge(ofChain("Vinhomes", own("c", "Vinhomes Central Park", TRAN_PHU, 1.0)),
                vietmap("v", "Nhà Thuốc Vinhomes Central Park Đường Trần Phú", CHO_QUAN, 1.0)))
                .containsExactly("c", "v");
    }

    /** "SG015 - Hoa Mai D2" is the Hoa Mai on its street, whatever the shop is called. */
    @Test
    void theOwnShopsOfAProvenBrandCanHaveAnyLabel() {
        Line there = vietmap("v", "Hoa Mai Đường Trần Phú", CHO_QUAN, 1.0);
        for (String name : List.of("Hoa Mai D2", "Hoa Mai Biển Mỹ Khê", "SG015 - Hoa Mai D2", "SG015 Hoa Mai", "Hoa Mai HM012")) {
            assertThat(merge(ofChain("Hoa Mai", own("c", name, TRAN_PHU, 1.0)), there)).as(name).containsExactly("c=v");
            assertThat(merge(own("c", name, TRAN_PHU, 1.0), there)).as("%s without a proof", name).containsExactly("c", "v");
            assertThat(merge(ofChain("Hoa Mai", own("c", name, "", 1.0)), there)).as("%s on any street", name)
                    .containsExactly("c", "v");
        }
        assertThat(merge(List.of(ofChain("Hoa Mai", own("a", "A1203 Hoa Mai", TRAN_PHU, 1.0)),
                ofChain("Hoa Mai", own("b", "A1204 Hoa Mai", TRAN_PHU, 1.01))), List.of(there)))
                .as("rooms of one building").containsExactly("a", "b", "v");
        assertThat(merge(List.of(ofChain("Hoa Mai", own("a", "Hoa Mai HM012", TRAN_PHU, 1.0)),
                ofChain("Hoa Mai", own("b", "Hoa Mai HM013", "200 Trần Phú" + AREA, 1.15))), List.of(there)))
                .as("the nearer of two shops on a street").containsExactly("a=v", "b");
        assertThat(merge(ofChain("SG", own("c", "SG-001 Hoa Mai Trần Phú", TRAN_PHU, 1.0)), there))
                .as("a code that all names start with").containsExactly("c=v");
        assertThat(merge(ofChain("HB24", own("c", "HB24 Landmark 81", TRAN_PHU, 1.0)),
                vietmap("v", "Landmark 81 Đường Trần Phú", CHO_QUAN, 1.0)))
                .as("the brand is no code").containsExactly("c", "v");
        assertThat(merge(ofChain("HB24", own("c", "HB24 - Landmark 81", TRAN_PHU, 1.0)),
                vietmap("v", "Landmark 81 HB24 Đường Trần Phú", CHO_QUAN, 1.0)))
                .as("the brand at the end").containsExactly("c=v");
        assertThat(merge(List.of(ofChain("Hoa Mai", own("a", "Hoa Mai D2", TRAN_PHU, 1.0)),
                ofChain("Hoa Mai", own("b", "Hoa Mai", TRAN_PHU, 1.1))), List.of(there)))
                .as("the plain name first").containsExactly("a", "b=v");
    }

    /** "Nhà Thuốc Linh Đàm" is another pharmacy in that quarter. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Nhà Thuốc Greenmed | Nhà Thuốc Greenmed Linh Đàm       | Nhà Thuốc Linh Đàm",
            "Moonlake Coffee     | Moonlake Coffee Hồ Gươm            | Cà Phê Hồ Gươm",
            "Nhà Thuốc Greenmed | Nhà Thuốc Greenmed Bệnh Viện Chợ Rẫy | Nhà Thuốc Bệnh Viện Chợ Rẫy",
            "Cửa Hàng Xăng Dầu Số | Cửa Hàng Xăng Dầu Số 8              | Cửa Hàng Xăng Dầu Moonoil Số 8"})
    void anOwnBrandIsNoCompany(String brand, String name, String other) {
        for (Double distance : Arrays.asList(NO_FOCUS, 1.0)) {
            Own shop = ofChain(brand, own("c", name, TRAN_PHU, distance));
            Line another = vietmap("1", other + " Đường Trần Phú", CHO_QUAN, distance);

            assertThat(merge(shop, another)).containsExactly("c", "1");
            assertThat(merge(shop, another, vietmap("2", name + " Đường Trần Phú", CHO_QUAN, distance)))
                    .containsExactly("c=2", "1");
            assertThat(merge(shop, another, vietmap("2", name + " Đường Lê Lợi", SAI_GON, distance)))
                    .containsExactly("c", "1", "2");
        }
    }

    /** An unproven company must not hide the exact name, nor make the place a chain. */
    @Test
    void aLineWithAnotherCompanyIsNotTheSameName() {
        Line other = vietmap("1", "Khách Sạn Blue Ocean Đường Trần Phú", CHO_QUAN, NO_FOCUS);
        Line elsewhere = vietmap("3", "Khách Sạn Ocean View Đường Lê Lợi", SAI_GON, NO_FOCUS);
        assertThat(merge(own("c", "Khách Sạn Ocean", TRAN_PHU, NO_FOCUS), other,
                vietmap("2", "Khách Sạn Ocean Đường Trần Phú", CHO_QUAN, NO_FOCUS), elsewhere))
                .containsExactly("c=2", "1", "3");

        assertThat(merge(own("c", "Cà Phê Sân Vườn", "Phường 4, Quận 5, TP.HCM", NO_FOCUS),
                vietmap("1", "Cà Phê Sân Vườn Đường Trần Phú", CHO_QUAN, NO_FOCUS),
                vietmap("2", "Cà Phê Paris Sân Vườn Đường Lê Lợi", CHO_QUAN, NO_FOCUS))).containsExactly("c=1", "2");

        assertThat(merge(own("c", "Cà Phê Sao Biển Xanh", TRAN_PHU, NO_FOCUS),
                vietmap("1", "Cà Phê Sao Mai Biển Xanh Đường Trần Phú", CHO_QUAN, NO_FOCUS),
                vietmap("2", "Cà Phê Mai Biển Xanh", SAI_GON, NO_FOCUS))).as("inside the name")
                .containsExactly("c", "1", "2");
        for (List<String> names : List.of(List.of("Nhà Thuốc Sao Mai", "Nhà Thuốc ABC Sao Mai"),
                List.of("Nhà Thuốc ABC Sao Mai", "Nhà Thuốc Sao Mai"))) {
            assertThat(merge(named(names.toArray(String[]::new)),
                    vietmap("v", "Nhà Thuốc Abc Sao Mai Đường Trần Phú", CHO_QUAN, NO_FOCUS)))
                    .as("%s", names).containsExactly("c=v");
        }
    }

    @Test
    void aShopOfAChainWithoutAnAddressCanBeInAnyCity() {
        assertThat(merge(own("c", "Nhà Thuốc Sao Mai Đường Số 2", "", NO_FOCUS),
                vietmap("v1", "Nhà Thuốc Abc Sao Mai Đường Số 2", CHO_QUAN, NO_FOCUS),
                vietmap("v2", "Nhà Thuốc Abc Sao Mai Đường Trần Phú", HAI_CHAU, NO_FOCUS)))
                .containsExactly("c", "v1", "v2");
        assertThat(merge(ofChain("Nhà Thuốc Sao Mai", own("c", "Nhà Thuốc Sao Mai Đường Số 2", "", NO_FOCUS)),
                vietmap("v", "Nhà Thuốc Sao Mai Đường Số 2", CHO_QUAN, NO_FOCUS))).containsExactly("c", "v");
    }

    @Test
    void aNameThatVietmapKnowsOnceNeedsNoAddress() {
        assertThat(merge(own("c", "Hoa Mai Đường Số 2", "", NO_FOCUS),
                vietmap("v", "Hoa Mai Đường Số 2", CHO_QUAN, NO_FOCUS))).containsExactly("c=v");
    }

    @Test
    void aStreetWithoutItsCityIsEnoughWhileVietmapKnowsOnlyOne() {
        assertThat(merge(own("c", "Tiệm Vàng Kim Thanh", "Lạc Long Quân, P10", NO_FOCUS),
                vietmap("v1", "Tiệm Vàng Kim Thanh Đường Lạc Long Quân", CHO_QUAN, NO_FOCUS),
                vietmap("v2", "Tiệm Vàng Kim Thanh Quốc Lộ 1A", HAI_CHAU, NO_FOCUS))).containsExactly("c=v1", "v2");
    }

    @Test
    void farAwayTheDistanceStillTellsWhichCityItIsIn() {
        assertThat(merge(own("c", "Nhà Thuốc Sao Mai Đường Số 2", "", 100.0),
                vietmap("v1", "Nhà Thuốc Abc Sao Mai Đường Số 2", CHO_QUAN, 100.1),
                vietmap("v2", "Nhà Thuốc Abc Sao Mai Đường Số 2", HAI_CHAU, 700.0)))
                .containsExactly("c=v1", "v2");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            // In one ward it can be the building that both are in.
            "Cà Phê Landmark 81   | Cà Phê Moonlake Landmark 81 | Cà Phê Moonlake Landmark 81 | Phường Chợ Quán",
            "Cà Phê Landmark 81   | Cà Phê Moonlake Landmark 81 | Công Ty Landmark Holding     | Phường Sài Gòn",
            "Nhà Thuốc Hoa Sao Mai | Nhà Thuốc Hoa Abc Sao Mai | Nhà Thuốc Hoa Sao Mai    | Phường Sài Gòn",
            "Nhà Thuốc Trần Phú   | Nhà Thuốc Greenmed Trần Phú | Nhà Thuốc Greenmed Trần Phú | Phường Sài Gòn",
            "Nhà Thuốc Sao Mai  | Nhà Thuốc 365 Sao Mai      | Nhà Thuốc 365 Sao Mai       | Phường Sài Gòn",
            "Nhà Thuốc Quận 5     | Nhà Thuốc Greenmed Quận 5  | Nhà Thuốc Greenmed Quận 5   | Phường Sài Gòn",
            "Nhà Thuốc Sao Mai  | Nhà Thuốc Minh Sao Mai     | Nhà Thuốc Minh Sao Mai     | Phường Sài Gòn",
            "Nha Khoa Mỹ Đình     | Nha Khoa Dentalux Mỹ Đình    | Nha Khoa Việt Đức Mỹ Đình    | Phường Sài Gòn",
            "Nhà Thuốc Hoa Hồng   | Nhà Thuốc Anna Hoa Hồng      | Nhà Thuốc Hoa Hồng Đường Lê Lợi | Phường Sài Gòn",
            "Landmark 81          | Moonlake Landmark 81        | Moonlake Landmark 81        | Phường Sài Gòn"})
    void anotherBrandIsNoCompanyOfAChain(String name, String other, String third, String ward) {
        for (Double distance : Arrays.asList(NO_FOCUS, 1.0)) {
            assertThat(merge(own("c", name, TRAN_PHU, distance), vietmap("v1", other, CHO_QUAN, distance),
                    vietmap("v2", third, ward + ", Thành phố Hồ Chí Minh", distance))).containsExactly("c", "v1", "v2");
        }
    }

    @Test
    void theKindOfTheWardIsNoWordOfTheName() {
        String area = "Xã Vĩnh Phước, Tỉnh Cà Mau";

        assertThat(merge(own("c", "Hoa Mai", "62 Trần Phú, " + area, NO_FOCUS),
                vietmap("v", "Hoa Mai X 62 Trần Phú", area, NO_FOCUS))).containsExactly("c=v");
        for (String other : List.of("Cà Phê T House", "Cà Phê House T", "Cà Phê X House")) {
            assertThat(merge(own("c", "Cà Phê House", "62 Trần Phú, " + area, NO_FOCUS),
                    vietmap("v", other + " Đường Trần Phú", area, NO_FOCUS))).as(other).containsExactly("c", "v");
        }
    }

    @Test
    void aShopNamedAfterItsStreetHasNoBrand() {
        String street = "Nhà Thuốc Đường Số 2";
        String shop = "Nhà Thuốc Greenmed Đường Số 2";

        assertThat(merge(ofChain("Nhà Thuốc Đường Số", own("c", street, "", 1.0)), vietmap("v", shop, CHO_QUAN, 1.0)))
                .containsExactly("c", "v");
        assertThat(merge(ofChain("Nhà Thuốc Greenmed", own("c", shop, "", 1.0)), vietmap("v", street, CHO_QUAN, 1.0)))
                .containsExactly("c", "v");
    }

    @Test
    void theKindOfAStreetInTheNameCanBeLeftOut() {
        for (String other : List.of("Hoa Mai 96 ĐT614", "Hoa Mai 96 Đường ĐT614", "Hoa Mai 96 ĐT614 P")) {
            assertThat(merge(own("c", "Hoa Mai 96 Đường DT614", "", 1.0), vietmap("v", other, CHO_QUAN, 1.0)))
                    .as(other).containsExactly("c=v");
        }
    }

    @Test
    void theOwnShopsOfAChainCanHaveLabels() {
        String address = "18 Tôn Đức Thắng, Phường Bến Nghé, Quận 1, TP.HCM";
        Line there = vietmap("1", "Orbit K Đường Tôn Đức Thắng", SAI_GON, NO_FOCUS);
        Line elsewhere = vietmap("2", "Orbit K Đường Bùi Viện", BEN_THANH, NO_FOCUS);
        for (String name : List.of("Orbit K HM012", "Orbit K 18", "Orbit K HM012 Tôn Đức Thắng")) {
            assertThat(merge(own("c", name, address, NO_FOCUS), there, elsewhere)).as(name).containsExactly("c=1", "2");
            assertThat(merge(own("c", name, address, NO_FOCUS), there)).as("%s can be in Orbit K", name)
                    .containsExactly("c", "1");
        }
        for (String other : List.of("Orbit K Kho", "Orbit K ATM", "Orbit K Phòng 18", "Orbit K 5", "Orbit K CGV",
                "Orbit K Tôn Đức Thắng 2")) {
            assertThat(merge(own("c", other, address, NO_FOCUS), there, elsewhere)).as(other)
                    .containsExactly("c", "1", "2");
        }
        assertThat(merge(own("c", "Orbit K HM012", address, NO_FOCUS), vietmap("1", "Orbit K", SAI_GON, NO_FOCUS),
                elsewhere)).as("on any street").containsExactly("c", "1", "2");
        assertThat(merge(own("c", "Orbit K HM012", address, 1.0), vietmap("1", "Orbit K", SAI_GON, 1.0),
                vietmap("2", "Orbit K", BEN_THANH, 2.0))).as("only as near").containsExactly("c", "1", "2");
    }

    @Test
    void ofTwoOwnShopsTheOneOnTheStreetOrTheNearerOneIsJoined() {
        String street = "18 Tôn Đức Thắng, Phường Bến Nghé, Quận 1, TP.HCM";
        String other = "45 Nguyễn Huệ, Phường Bến Nghé, Quận 1, TP.HCM";
        List<Own> none = List.of(own("a", "Orbit K", street, NO_FOCUS), own("b", "Orbit K", other, NO_FOCUS));
        assertThat(merge(none, List.of(vietmap("v", "Orbit K Đường Nguyễn Huệ", SAI_GON, NO_FOCUS))))
                .containsExactly("a", "b=v");
        assertThat(merge(none, List.of(vietmap("v", "Orbit K", SAI_GON, NO_FOCUS)))).as("nothing says which")
                .containsExactly("a", "b", "v");
        assertThat(merge(List.of(own("a", "Orbit K", street, 1.0), own("b", "Orbit K", other, 1.1)),
                List.of(vietmap("v", "Orbit K", SAI_GON, 1.08)))).containsExactly("a", "b=v");
    }

    @Test
    void twoOwnShopsWithTheSameRoughAddressAreStillTwo() {
        Own one = own("a", "Orbit K", "Quận 1, TP.HCM", NO_FOCUS);
        Place place = new Place("b", "Orbit K", Address.of(one.address()), new GeoPoint(10.1, 106.1), Map.of("Id", "b"));
        Own two = new Own(new Ranked(SearchResult.dataset(place, NO_FOCUS, DisplayType.AS_WRITTEN), SCORE),
                one.address(), one.location(), one.names(), List.of());
        assertThat(merge(List.of(one, two), List.of(vietmap("v", "Orbit K Đường Nguyễn Huệ", SAI_GON, NO_FOCUS))))
                .containsExactly("a", "b", "v");
    }

    @Test
    void placesOfTheDatasetAreNeverMergedWithEachOther() {
        for (Double distance : Arrays.asList(NO_FOCUS, 1.0)) {
            assertThat(merge(List.of(own("a", "Hoa Mai", TRAN_PHU, distance), own("b", "Hoa Mai", TRAN_PHU, distance)),
                    List.of(vietmap("v", "Hoa Mai", CHO_QUAN, distance)))).containsExactly("a=v", "b");
        }
    }

    /** Real results of VietMap, which lists large places several times. */
    @Test
    void everyLineOfVietmapForOneOwnPlaceIsJoined() {
        String today = "Phường Vườn Lài, Thành phố Hồ Chí Minh";
        assertThat(merge(own("c", "Bệnh viện Nhi Đồng 1",
                        "341 Sư Vạn Hạnh, Phường 10, Quận 10, Thành phố Hồ Chí Minh", 3.456),
                vietmap("1", "Bệnh Viện Nhi Đồng 1 Đường Sư Vạn Hạnh", today, 3.529),
                vietmap("2", "Bệnh Viện Nhi Đồng 1 Đường Sư Vạn Hạnh", today, 3.419),
                vietmap("other house", "Bệnh Viện Nhi Đồng 1 - 359 Lý Thái Tổ", today, 3.547),
                vietmap("5", "Bệnh Viện Nhi Đồng 1", today, 3.593),
                vietmap("gate", "Bệnh Viện Nhi Đồng 1 Cổng Cấp Cứu Đường Sư Vạn Hạnh", today, 3.419)))
                .containsExactly("c=2", "other house", "gate");

        assertThat(merge(own("c", "Dinh Độc Lập", "135 Nam Kỳ Khởi Nghĩa, P.Bến Thành, Q.1, TP.HCM", NO_FOCUS),
                vietmap("1", "Dinh Độc Lập", BEN_THANH, NO_FOCUS),
                vietmap("2", "Dinh Độc Lập Nam Kỳ Khởi Nghĩa", BEN_THANH, NO_FOCUS),
                vietmap("cafe", "Dinh Độc Lập Cafe Huyền Trân Công Chúa", BEN_THANH, NO_FOCUS),
                vietmap("6", "Dinh Độc Lập Đường Nam Kỳ Khởi Nghĩa", BEN_THANH, NO_FOCUS)))
                .containsExactly("c=2", "cafe");
    }

    @Test
    void aJoinedPlaceHasTheBestScoreAndThePlaceOfItsFirstLine() {
        Score partial = new Score(Score.MatchType.PARTIAL, 0.5, SCORE.signals());
        Own own = own("c", "Vincom", "72 Lê Thánh Tôn, Phường Bến Nghé, Quận 1, TP.HCM", 0.18);
        Own weak = new Own(new Ranked(own.ranked().result(), partial), own.address(), own.location(), own.names(), List.of());

        DuplicateMerger.Merged merged = DuplicateMerger.merge(
                List.of(weak, own("other", "Chợ Cá", "", 0.18)), List.of(
                        vietmap("a", "Vincom Landmark 81", SAI_GON, 3.0),
                        vietmap("b", "Vincom Lê Thánh Tôn", SAI_GON, 0.19),
                        vietmap("c", "Vincom Đường Lê Thánh Tôn", SAI_GON, 0.18)));

        assertThat(merged.dataset()).extracting(DuplicateMerger.Placed::mostBefore).containsExactly(1, 1);
        assertThat(merged.dataset().getFirst().ranked().score()).isEqualTo(SCORE);
        assertThat(merged.vietmap()).hasSize(1);
    }

    @Test
    void whatOnlyVietmapHasIsNeverChanged() {
        List<Line> external = List.of(vietmap("a", "Vincom Lê Thánh Tôn", SAI_GON, 0.18),
                vietmap("b", "Vincom Đường Lê Thánh Tôn", SAI_GON, 0.18), vietmap("a", "Vincom", SAI_GON, 0.18),
                vietmap(null, "Vincom", SAI_GON, 0.18), vietmap("c", "Vincom", "", NO_FOCUS), vietmap("d", "", "", 0.1));
        List<Ranked> lines = external.stream().map(Line::ranked).toList();

        assertThat(DuplicateMerger.merge(List.of(), external).vietmap()).isEqualTo(lines);
        assertThat(DuplicateMerger.merge(List.of(own("c", "Chợ Cá", "", 0.18), own("d", "?", "", 0.18)), external)
                .vietmap()).isEqualTo(lines);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "?", "Hoa Mai"})
    void oneOrNoSourceIsFine(String name) {
        assertThat(merge(List.of(), List.of())).isEmpty();
        assertThat(merge(List.of(own("c", name, "", NO_FOCUS)), List.of())).containsExactly("c");
        assertThat(merge(List.of(), List.of(vietmap("v", name, "", NO_FOCUS)))).containsExactly("v");
    }
}
