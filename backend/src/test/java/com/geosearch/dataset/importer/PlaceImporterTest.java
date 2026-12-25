package com.geosearch.dataset.importer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import com.geosearch.geography.model.Address;
import com.geosearch.geography.model.AdminAreas;
import com.geosearch.place.model.GeoPoint;
import com.geosearch.place.model.Place;
import com.geosearch.common.exception.ApiException;
import com.geosearch.common.io.TableReader;
import com.geosearch.support.SampleData;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.dhatim.fastexcel.Workbook;
import org.dhatim.fastexcel.VisibilityState;
import org.dhatim.fastexcel.Worksheet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class PlaceImporterTest {

    private static PlaceImporter.Result load(Object[]... rows) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Workbook workbook = new Workbook(out, "test", "1.0")) {
            Worksheet sheet = workbook.newWorksheet("Sheet1");
            for (int r = 0; r < rows.length; r++) {
                for (int c = 0; c < rows[r].length; c++) {
                    switch (rows[r][c]) {
                        case null -> { }
                        case Number number -> sheet.value(r, c, number);
                        case Boolean bool -> sheet.value(r, c, bool);
                        case Object text -> sheet.value(r, c, text.toString());
                    }
                }
            }
        }
        return SampleData.IMPORTER.read(new ByteArrayInputStream(out.toByteArray()));
    }

    @Test
    void loadsTheSampleFile() throws Exception {
        PlaceImporter.Result result = SampleData.load();

        assertThat(result.skipped()).isEmpty();
        assertThat(result.places()).hasSize(108).contains(new Place("HM-003", "Nhà Thuốc Hoa Mai 18/C",
                Address.of("Đường DT614"), new GeoPoint(15.3120, 107.9045), Map.of(
                        "Id", "HM-003", "Name", "Nhà Thuốc Hoa Mai 18/C",
                        "Address", "Đường DT614", "Point", "15.3120,107.9045")));
    }

    @Test
    void payloadHoldsEveryColumnInFileOrder() throws Exception {
        List<Place> places = load(
                new String[] {"Phone", "Name", "Id", "Point", "Address", null, "Giờ mở cửa"},
                new String[] {"1900 6928", "A", "a", "10.5, 105.5", "Phố X", "no column name", "7h - 22h"},
                new String[] {null, "B", "b", "11,106", null, null, null}).places();

        assertThat(places).extracting(place -> place.address().text()).containsExactly("Phố X", "");
        assertThat(places.get(0).payload()).containsExactly(
                Map.entry("Phone", "1900 6928"), Map.entry("Name", "A"), Map.entry("Id", "a"),
                Map.entry("Point", "10.5, 105.5"), Map.entry("Address", "Phố X"), Map.entry("Giờ mở cửa", "7h - 22h"));
        assertThat(places.get(1).payload()).containsEntry("Phone", "").hasSize(6);
    }

    @Test
    void readsTheOptionalColumnsOfAdministrativeIds() throws Exception {
        assertThat(load(
                new String[] {"Id", "Name", "Address", "Point", "cityid", "DistId", "WardId"},
                new String[] {"a", "A", "", "10,105", "12", "1292", "984332"},
                new String[] {"b", "B", "", "10,105", "HCM", "-1", "1.5"},
                new String[] {"c", "C", "", "10,105"}).places())
                .extracting(place -> AdminAreas.names(place.address().areas().old()))
                .containsExactly("Phường 9, Quận 5, Thành phố Hồ Chí Minh", "", "");
    }

    @Test
    void readsNumbersAndBooleansAsText() throws Exception {
        assertThat(load(
                new Object[] {"Id", "Name", "Address", "Point", "Phone", "Open"},
                new Object[] {12345, 7, 22.5, "10,105", 84901234567890L, true}).places()).singleElement().satisfies(place -> {
                    assertThat(place.id()).isEqualTo("12345");
                    assertThat(place.name()).isEqualTo("7");
                    assertThat(place.payload().values())
                            .containsExactly("12345", "7", "22.5", "10,105", "84901234567890", "TRUE");
                });
    }

    @Test
    void reportsRowsThatCannotBeSearched() throws Exception {
        PlaceImporter.Result result = load(
                new String[] {"Id", "Name", "Address", "Point"},
                new String[] {null, "A", "", "10,105"},
                new String[] {"b", " ", "", "10,105"},
                new String[] {"c", "C", "", "91,105"},
                new String[] {},
                new String[] {null, " ", null, ""},
                new String[] {"d", "D".repeat(500), "", "10,105"},
                new String[] {"e", "E".repeat(501), "", "10,105"});

        assertThat(result.places()).extracting(Place::id).containsExactly("d");
        assertThat(result.skipped()).as("empty rows are not a mistake").containsExactly(
                new PlaceImporter.Skipped(2, "Id is empty"),
                new PlaceImporter.Skipped(3, "Name is empty"),
                new PlaceImporter.Skipped(4,
                        "Point is not \"lat,lng\" with a latitude from -90 to 90 and a longitude from -180 to 180"),
                new PlaceImporter.Skipped(8, "Name is longer than 500 characters"));
    }

    @Test
    void theAddressIsOptional() throws Exception {
        assertThat(load(new String[] {"Id", "Name", "Point"}, new String[] {"a", "A", "10,105"}).places())
                .singleElement().extracting(Place::address).isEqualTo(Address.of(""));
    }

    @Test
    void explainsWhatIsWrongWithTheContent() {
        assertThatExceptionOfType(ApiException.class).isThrownBy(() -> load(new String[] {"Id", "Name", "Address"}))
                .withMessage("The columns Id, Name and Point are required (Lat and Lng can be used instead of Point). "
                        + "The columns found are: Id, Name, Address");
        assertThatExceptionOfType(ApiException.class).isThrownBy(PlaceImporterTest::load)
                .withMessageContaining("are required");
        assertThatExceptionOfType(ApiException.class).isThrownBy(() -> load(
                new String[] {"Id", "Name", "Address", "Point"}, new String[] {"a", "A", "", "wrong"}))
                .withMessageStartingWith("No row can be used. Row 2: Point is not");
        assertThatExceptionOfType(ApiException.class)
                .isThrownBy(() -> load(new String[] {"Id", "Name", "Address", "Point", "Tel", "Tel"}))
                .withMessage("There is more than one column named Tel");
    }

    static List<byte[]> filesThatAreNotExcel() throws IOException {
        byte[] sample = SampleData.open().readAllBytes();
        byte[] damaged = sample.clone();
        Arrays.fill(damaged, 200, sample.length / 2, (byte) 7);
        return List.of(
                Arrays.copyOf(sample, sample.length / 2),
                damaged,
                zip("readme.txt", "text"),
                zip("xl/workbook.xml", "<workbook><sheets/></workbook>"),
                zip("xl/workbook.xml", "not xml"));
    }

    private static byte[] zip(String name, String content) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry(name));
            zip.write(content.getBytes(StandardCharsets.UTF_8));
        }
        return out.toByteArray();
    }

    @Test
    void rejectsOldAndPasswordProtectedExcelFiles() {
        byte[] ole = Arrays.copyOf(new byte[] {(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0}, 2048);

        assertThatExceptionOfType(ApiException.class).isThrownBy(() -> SampleData.IMPORTER.read(new ByteArrayInputStream(ole)))
                .withMessageContaining("password");
    }

    private static PlaceImporter.Result csv(String text) throws IOException {
        return SampleData.IMPORTER.read(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
    }

    @ParameterizedTest
    @ValueSource(strings = {",", ";", "\t"})
    void readsCsvWithEachSeparator(String separator) throws IOException {
        String text = String.join(separator, "Id", "Name", "Address", "Point", "Ghi chú") + "\r\n"
                + String.join(separator, "a", "Chợ Mới", "\"Số 1; phố, Huế\"", "\"10.5,105.5\"", "\"hai\ndòng, \"\"ngoặc\"\"\"");

        assertThat(csv(text).places()).singleElement().satisfies(place -> {
            assertThat(place.name()).isEqualTo("Chợ Mới");
            assertThat(place.address().text()).isEqualTo("Số 1; phố, Huế");
            assertThat(place.point()).isEqualTo(new GeoPoint(10.5, 105.5));
            assertThat(place.payload()).containsEntry("Ghi chú", "hai\ndòng, \"ngoặc\"");
        });
    }

    @Test
    void readsByteOrderMarksAndBackslashes() throws IOException {
        String text = "\uFEFFid,NAME,address,point\na,C:\\temp\\,,\"10,105\"\n";

        for (Charset charset : List.of(StandardCharsets.UTF_8, StandardCharsets.UTF_16LE, StandardCharsets.UTF_16BE)) {
            assertThat(SampleData.IMPORTER.read(new ByteArrayInputStream(text.getBytes(charset))).places())
                    .singleElement().satisfies(place -> assertThat(place.name()).isEqualTo("C:\\temp\\"));
        }
    }

    @Test
    void readsJsonFilesInEveryEncodingOfTheOthers() throws IOException {
        String text = "\uFEFF\n [{\"Id\":\"a\",\"Name\":\"Chợ Mới\",\"Point\":\"10,105\"}]";

        for (Charset charset : List.of(StandardCharsets.UTF_8, StandardCharsets.UTF_16LE, StandardCharsets.UTF_16BE)) {
            assertThat(SampleData.IMPORTER.read(new ByteArrayInputStream(text.getBytes(charset))).places())
                    .as("%s", charset).singleElement()
                    .satisfies(place -> assertThat(place.name()).isEqualTo("Chợ Mới"));
        }
    }

    @Test
    void reportsBrokenCsvRowsByTheirRowNumber() throws IOException {
        PlaceImporter.Result result = csv("""
                Id,Name,Address,Point
                a,A,,10,105

                b,B,,"10,105"
                c,C
                d,D,,"10,105",,,
                """);

        assertThat(result.places()).extracting(Place::id).containsExactly("b", "d");
        assertThat(result.skipped()).extracting(PlaceImporter.Skipped::row)
                .as("comma without quotes, then too few columns").containsExactly(2, 5);
        assertThat(result.skipped().getFirst().reason()).contains("comma without quotes");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "'Id,Name,Address,Point\na,\"A,,x'   | Row 2 has a value whose quote is never closed",
            "'Id,Name,Lat,Lng\n1,\"A\" B,10,106\n2,\"C\",10,106' | Row 2 has text after a closing quote",
            "'Id,Name,Lat,Lng\r1,A,10,106\r2,\"B\"C,10,106' | Row 3 has text after a closing quote",
            "'Id,Name,Address,Point'             | There are no rows",
            "'just some text'                    | are required",
            "'Id,Name,Address,Point,Tel,tel'     | more than one column named tel",
    })
    void explainsWhatIsWrongWithACsvFile(String text, String message) {
        assertThatExceptionOfType(ApiException.class).isThrownBy(() -> csv(text.replace("\\n", "\n")))
                .withMessageContaining(message);
    }

    @Test
    void quotesInsideOfAValueStayInIt() throws IOException {
        PlaceImporter.Result result = csv("""
                Id,Name,Lat,Lng
                1,Ống 5" nhựa,10,106
                2,"Quán ""Ngon"" Phở",10,106
                3,"",10,106
                """);

        assertThat(result.places()).extracting(Place::name).containsExactly("Ống 5\" nhựa", "Quán \"Ngon\" Phở");
        assertThat(result.skipped()).containsExactly(new PlaceImporter.Skipped(4, "Name is empty"));
    }

    @Test
    void readsLineEndsOfOldMacFiles() throws IOException {
        PlaceImporter small = new PlaceImporter(SampleData.DIRECTORY, new TableReader.Limits(10, 4));

        assertThat(small.read("Id,Name,Lat,Lng\ra,A,10,105\rb,B,10,105\r".getBytes(StandardCharsets.UTF_8)).places())
                .extracting(Place::id).containsExactly("a", "b");
    }

    @Test
    void emptyColumnsAtTheEndDoNotCount() throws IOException {
        PlaceImporter small = new PlaceImporter(SampleData.DIRECTORY, new TableReader.Limits(10, 6));

        PlaceImporter.Result result = small.read("Id,Name,Point,Address,,\na,A,\"10,105\",197 Trần Phú, Phường 4,\n"
                .concat("b,B,\"10,105\",,,\n").getBytes(StandardCharsets.UTF_8));

        assertThat(result.places()).extracting(Place::id).containsExactly("b");
        assertThat(result.skipped()).singleElement().satisfies(
                row -> assertThat(row.reason()).contains("comma without quotes"));
        String[] wide = Stream.concat(Stream.of("Id", "Name", "Point"), Stream.generate(() -> "").limit(600))
                .toArray(String[]::new);
        assertThat(load(wide, new String[] {"a", "A", "10,105"}).places()).hasSize(1);
    }

    @Test
    void rejectsTextThatIsNotUtf8AndBinaryFiles() {
        byte[] latin = "Id,Name,Address,Point\na,Ch\u00e9,,\"1,1\"".getBytes(StandardCharsets.ISO_8859_1);
        byte[] binary = {'a', 0, 'b'};

        assertThatExceptionOfType(ApiException.class).isThrownBy(() -> SampleData.IMPORTER.read(new ByteArrayInputStream(latin)))
                .withMessageContaining("not UTF-8");
        assertThatExceptionOfType(ApiException.class).isThrownBy(() -> SampleData.IMPORTER.read(new ByteArrayInputStream(binary)))
                .withMessage("The file is not a .xlsx, .csv or .json file");
        assertThatExceptionOfType(ApiException.class).isThrownBy(() -> SampleData.IMPORTER.read(new ByteArrayInputStream(new byte[0])))
                .withMessage("The file is empty");
    }

    @Test
    void readsLatAndLngInsteadOfPoint() throws IOException {
        assertThat(csv("Id,Name,Lat,Lng\na,A,10.5,105.25\nb,B,95,105\n").places())
                .singleElement().satisfies(place -> {
                    assertThat(place.point()).isEqualTo(new GeoPoint(10.5, 105.25));
                    assertThat(place.payload()).containsEntry("Lat", "10.5").containsEntry("Lng", "105.25");
                });
    }

    @Test
    void understandsOtherNamesOfTheColumns() throws IOException {
        assertThat(csv("Mã,Tên,Địa chỉ,Vĩ độ,Kinh độ,City_Id\na,Chợ Mới,Phố Huế,10.5,105.25,12\n").places())
                .singleElement().satisfies(place -> {
                    assertThat(place.id()).isEqualTo("a");
                    assertThat(place.name()).isEqualTo("Chợ Mới");
                    assertThat(place.address().text()).isEqualTo("Phố Huế");
                    assertThat(place.point()).isEqualTo(new GeoPoint(10.5, 105.25));
                    assertThat(place.payload()).containsEntry("Tên", "Chợ Mới");
                });
        assertThat(csv("ID,NAME,Coordinates\na,A,\"10,105\"\n").places()).hasSize(1);
        assertThat(csv("id,name,LATITUDE,LON\na,A,10,105\n").places()).hasSize(1);
    }

    @Test
    void readsNumbersWithADecimalComma() throws IOException {
        assertThat(csv("Id;Name;Lat;Lng\na;A;10,5;105,25\n").places())
                .singleElement().extracting(Place::point).isEqualTo(new GeoPoint(10.5, 105.25));
        assertThat(csv("Id,Name,Point\na,A,\"10,5;105,25\"\n").places())
                .singleElement().extracting(Place::point).isEqualTo(new GeoPoint(10.5, 105.25));
    }

    @Test
    void readsPositionsWithTheLongitudeFirstAndCorrectsThem() throws IOException {
        for (String point : List.of("\"105.8,21.5\"", "\" 105.8 , 21.5 \"", "\"105,8;21,5\"",
                "\"(105.8, 21.5)\"")) {
            assertThat(csv("Id,Name,Point\na,A," + point + "\n").places()).as(point).singleElement()
                    .satisfies(place -> {
                        assertThat(place.point()).isEqualTo(new GeoPoint(21.5, 105.8));
                        assertThat(place.payload()).containsEntry("Point", "21.5,105.8");
                    });
        }
        for (String file : List.of("Id,Name,Lat,Lng\na,A,105.80,21.5\n", "Id;Name;Lng;Lat\na;A;21,5;105,80\n",
                "[{\"Id\":\"a\",\"Name\":\"A\",\"Lat\":105.80,\"Lng\":21.5}]")) {
            assertThat(csv(file).places()).as(file).singleElement().satisfies(place -> {
                assertThat(place.point()).isEqualTo(new GeoPoint(21.5, 105.8));
                assertThat(place.payload().get("Lat")).startsWith("21");
                assertThat(place.payload().get("Lng")).startsWith("105");
            });
        }
        assertThat(csv("Id,Name,Point\na,A,\"105.8,21.5\"\nb,B,\"95,105\"\n").skipped())
                .as("no order makes it a position").extracting(PlaceImporter.Skipped::row).containsExactly(3);
    }

    @Test
    void readsAJsonFile() throws IOException {
        String json = "\uFEFF \r\n[{\"Id\": \"a\", \"Name\": \"Chợ\", \"Point\": \"10,105\"}]";

        assertThat(csv(json).places()).extracting(Place::name).containsExactly("Chợ");
        assertThatExceptionOfType(ApiException.class).isThrownBy(() -> csv("{\"Id\": \"a\"}"))
                .withMessage("JSON must be an array of objects, in UTF-8");
    }

    @Test
    void aCsvFileCanStartWithTheLettersOfAZipFile() throws IOException {
        assertThat(csv("PK,Id,Name,Point\n1,a,A,\"10,105\"\n").places()).extracting(Place::id).containsExactly("a");
    }

    @Test
    void readsRecordsOfJsonOrADatabase() {
        List<Map<String, Object>> records = List.of(
                Map.of("id", "a", "NAME", "Chợ Mới", "Point", "10.5,105.5", "Rating", new BigDecimal("4.50")),
                Map.of("Id", 2, "Name", "Chợ Cũ", "Lat", 105.25, "Lng", 10, "Open", true),
                Map.of("Id", "c", "Name", "Chợ Cá"));

        PlaceImporter.Result result = new PlaceImporter(SampleData.DIRECTORY, TableReader.Limits.NONE).read(records);

        assertThat(result.places()).extracting(Place::id).containsExactly("a", "2");
        assertThat(result.places().getFirst().payload()).containsEntry("Rating", "4.5").doesNotContainKey("Lat");
        assertThat(result.places().get(1).point()).isEqualTo(new GeoPoint(10, 105.25));
        assertThat(result.skipped()).extracting(PlaceImporter.Skipped::row).containsExactly(3);
        assertThatExceptionOfType(ApiException.class).isThrownBy(() -> SampleData.IMPORTER.read(
                        List.of(Map.of("Id", "a", "Name", "A", "Point", "1,1", "Tags", List.of("x")))))
                .withMessage("The value of Tags must be text, a number or a boolean");
    }

    @Test
    void numbersThatAreNotFiniteAreEmpty() {
        assertThat(SampleData.IMPORTER.read(List.of(Map.of(
                        "Id", "a", "Name", "A", "Point", "1,1", "Rating", Double.NaN, "Score", Float.POSITIVE_INFINITY)))
                .places().getFirst().payload()).containsEntry("Rating", "").containsEntry("Score", "");
    }

    @Test
    void refusesMoreRowsOrColumnsThanTheLimits() {
        PlaceImporter small = new PlaceImporter(SampleData.DIRECTORY, new TableReader.Limits(2, 4));

        assertThatExceptionOfType(ApiException.class).isThrownBy(() -> small.read(new ByteArrayInputStream(
                        "Id,Name,Point\na,A,\"1,1\"\nb,B,\"1,1\"\nc,C,\"1,1\"\n".getBytes(StandardCharsets.UTF_8))))
                .withMessage("There are more than 2 rows");
        assertThatExceptionOfType(ApiException.class).isThrownBy(() -> small.read(new ByteArrayInputStream(
                        "Id,Name,Point,A,B\n".getBytes(StandardCharsets.UTF_8))))
                .withMessage("A row has more than 4 columns");
        assertThat(small.read(List.of(Map.of("Id", "a", "Name", "A", "Point", "1,1"))).places()).hasSize(1);
    }

    @Test
    void emptyRowsDoNotCountAndKeepTheRowNumbers() throws IOException {
        PlaceImporter small = new PlaceImporter(SampleData.DIRECTORY, new TableReader.Limits(2, 4));

        PlaceImporter.Result csv = small.read(("\n;;\nId;Name;Point\n\na;A;1,1\n" + ";;\n".repeat(20) + "b;;1,1\n;;\n")
                .getBytes(StandardCharsets.UTF_8));
        PlaceImporter.Result excel = load(new String[] {}, new String[] {" ", ""}, new String[] {"Id", "Name", "Point"},
                new String[] {}, new String[] {"a", "A", "1,1"}, new String[] {"", ""}, new String[] {"b", "", "1,1"});

        assertThat(csv.places()).extracting(Place::id).containsExactly("a");
        assertThat(csv.skipped()).containsExactly(new PlaceImporter.Skipped(26, "Name is empty"));
        assertThat(excel.places()).extracting(Place::id).containsExactly("a");
        assertThat(excel.skipped()).containsExactly(new PlaceImporter.Skipped(7, "Name is empty"));
    }

    @Test
    void spacesThatNobodySeesDoNotMatter() throws IOException {
        String[] header = {"\u200BId\u00A0", "Name", "Address", "Point\u200E"};
        String[] first = {"a\u00A0", "\u00A0Chợ Mới", "Phố X\u200B", "10.757,\u00A0106.676"};
        String[] second = {"\u202Ab\u202C", "Chợ Cũ", "", "10.757,106.676\u00A0"};
        String csv = Stream.of(header, first, second)
                .map(row -> "\"" + String.join("\",\"", row) + "\"\n")
                .collect(Collectors.joining());
        PlaceImporter.Result json = SampleData.IMPORTER.read(List.of(
                Map.of("Id\u00A0", "a\u00A0", "Name", "\u00A0Chợ Mới", "Point", "10.757,\u00A0106.676\u200B"),
                Map.of("Id", "\u202Ab\u202C", "Name", "Chợ Cũ", "Point", "10.757,106.676")));

        for (PlaceImporter.Result result : List.of(load(header, first, second), json,
                SampleData.IMPORTER.read(csv.getBytes(StandardCharsets.UTF_8)))) {
            assertThat(result.skipped()).isEmpty();
            assertThat(result.places()).extracting(Place::id).containsExactly("a", "b");
            assertThat(result.places()).extracting(Place::name).containsExactly("Chợ Mới", "Chợ Cũ");
            assertThat(result.places()).extracting(Place::point).containsOnly(new GeoPoint(10.757, 106.676));
            assertThat(result.places().getFirst().payload()).containsKeys("Id", "Name", "Point");
        }
    }

    @Test
    void refusesARecordThatIsTheWholeFileBeforeReadingIt() {
        PlaceImporter small = new PlaceImporter(SampleData.DIRECTORY, new TableReader.Limits(10, 4));

        assertThatExceptionOfType(ApiException.class).isThrownBy(() -> small.readJson(
                        "[{\"a\":1,\"b\":1,\"c\":1,\"d\":1,\"e\":1, and so on".getBytes(StandardCharsets.UTF_8)))
                .withMessage("A row has more than 4 columns");
    }

    @Test
    void refusesARowThatIsTheWholeFileBeforeReadingIt() {
        PlaceImporter small = new PlaceImporter(SampleData.DIRECTORY, new TableReader.Limits(10, 4));

        assertThatExceptionOfType(ApiException.class).isThrownBy(() -> small.read(new ByteArrayInputStream(
                        ("Id,Name,Point\na,\"A,B,C,D,E\",\"1,1\"\n" + ",".repeat(1_000)).getBytes(StandardCharsets.UTF_8))))
                .withMessage("A row has more than 4 columns");
    }

    @Test
    void recordsCanNameTheirColumnsDifferently() {
        PlaceImporter.Result result = SampleData.IMPORTER.readJson("""
                [{"Id": "a", "Name": "A", "Point": "10,105"}, {"Mã": "b", "Tên": "B", "Toạ độ": "10,105"},
                 {"id": "c", "ten": "C", "Latitude": 10, "Longitude": 105}, {"Id": "d", "Name": "D"}]
                """.getBytes(StandardCharsets.UTF_8));

        assertThat(result.places()).extracting(Place::name).containsExactly("A", "B", "C");
        assertThat(result.skipped()).extracting(PlaceImporter.Skipped::row).containsExactly(4);
    }

    @Test
    void aNumberWithAHugeExponentKeepsIt() throws IOException {
        assertThat(SampleData.IMPORTER.readJson(
                        "[{\"Id\":\"a\",\"Name\":\"A\",\"Point\":\"1,1\",\"X\":1E2000000000,\"Y\":1.50E2}]"
                                .getBytes(StandardCharsets.UTF_8)).places().getFirst().payload())
                .containsEntry("X", "1E+2000000000").containsEntry("Y", "150");
        assertThat(SampleData.IMPORTER.read(new ByteArrayInputStream(workbook("<c r=\"D2\"><v>1E2000000000</v></c>")))
                .places().getFirst().payload()).containsEntry("Opens", "1E+2000000000");
    }

    @ParameterizedTest
    @ValueSource(strings = {"[1]", "[null]", "[{}, 2]", "[{}] x", "[{}]]", "[{\"Id\": \"a\"", "null", "7", "{}"})
    void jsonHasToBeOneArrayOfObjects(String json) {
        assertThatExceptionOfType(ApiException.class)
                .isThrownBy(() -> SampleData.IMPORTER.readJson(json.getBytes(StandardCharsets.UTF_8)))
                .withMessage("JSON must be an array of objects, in UTF-8");
    }

    @Test
    void refusesExcelFilesThatNeedFarMoreMemoryThanTheirSize() throws IOException {
        byte[] beyondTheLastColumn = workbook("<c r=\"ZZZZZZ2\"><v>1</v></c>");
        byte[] manyCells = workbook("<c/>".repeat(20_000));
        byte[] longText = workbook("<c t=\"inlineStr\"><is><t>" + "a".repeat(9 << 20) + "</t></is></c>");
        byte[] longTextInPieces = workbook("<c t=\"inlineStr\"><is>" + "<r><t>aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa</t></r>"
                .repeat(300_000) + "</is></c>");
        byte[] longTextOfTags = workbook("<c t=\"inlineStr\"><is><t><![CDATA[" + "<".repeat(9 << 20) + "]]></t></is></c>");

        for (byte[] file : List.of(beyondTheLastColumn, manyCells, longText, longTextInPieces, longTextOfTags)) {
            assertThat(file.length).isLessThan(100_000);
            assertThatExceptionOfType(ApiException.class)
                    .isThrownBy(() -> SampleData.IMPORTER.read(new ByteArrayInputStream(file)))
                    .withMessageMatching("The .xlsx file cannot be read, a (row has more columns|cell is too long).*");
        }
    }

    @Test
    void readsCellsWithTextInCdata() throws IOException {
        byte[] file = workbook("<c r=\"D2\" t=\"inlineStr\"><is><t><![CDATA[7h < 22h]]]></t></is></c>");

        assertThat(SampleData.IMPORTER.read(new ByteArrayInputStream(file)).places().getFirst().payload())
                .containsEntry("Opens", "7h < 22h]");
    }

    @Test
    void readsExcelCellsAsExcelShowsThem() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Workbook workbook = new Workbook(out, "test", "1.0")) {
            Worksheet sheet = workbook.newWorksheet("Sheet1");
            String[] header = {"Id", "Name", "Point", "Opened", "Checked", "Sum", "Code"};
            for (int c = 0; c < header.length; c++) {
                sheet.value(0, c, header[c]);
            }
            sheet.value(1, 0, "a");
            sheet.value(1, 1, "A");
            sheet.value(1, 2, "10,105");
            sheet.value(1, 3, LocalDate.of(2024, 5, 1));
            sheet.style(1, 3).format("dd/mm/yyyy").set();
            sheet.value(1, 4, LocalDateTime.of(2024, 5, 1, 7, 30));
            sheet.style(1, 4).format("yyyy-mm-dd hh:mm").set();
            sheet.value(1, 5, 0.1 + 0.2);
            sheet.value(1, 6, 1234567);
            sheet.style(1, 6).format("#,##0").set();
        }

        assertThat(SampleData.IMPORTER.read(new ByteArrayInputStream(out.toByteArray())).places().getFirst().payload())
                .containsEntry("Opened", "2024-05-01")
                .containsEntry("Checked", "2024-05-01 07:30:00")
                .containsEntry("Sum", "0.3")
                .containsEntry("Code", "1234567");
    }

    @Test
    void readsTimesDatesOfFormulasAndCellsExcelCannotShowAsDates() throws IOException {
        byte[] file = workbook("<c r=\"D2\" s=\"2\"><v>0.3125</v></c>"
                + "<c r=\"E2\" s=\"1\"><f>DATE(2024,5,1)</f><v>45413</v></c>"
                + "<c r=\"F2\" s=\"1\"><v>-1</v></c>"
                + "<c r=\"G2\" s=\"1\"><v>1E+30</v></c>"
                + "<c r=\"H2\" t=\"e\"><v>#N/A</v></c>");

        assertThat(SampleData.IMPORTER.read(new ByteArrayInputStream(file)).places().getFirst().payload())
                .containsEntry("Opens", "07:30")
                .containsEntry("Opened", "2024-05-01")
                .containsEntry("Negative", "-1")
                .containsEntry("Huge", "1000000000000000000000000000000")
                .containsEntry("Error", "");
    }

    /** Of a formula with a text as its result, and of programs that write every text this way. */
    @Test
    void textThatLooksLikeANumberStaysText() throws IOException {
        byte[] file = workbook("<c r=\"D2\" t=\"str\"><v>0901234567</v></c>"
                + "<c r=\"E2\" t=\"str\"><f>TEXT(7,\"000\")</f><v>007</v></c>"
                + "<c r=\"F2\" t=\"b\"><f>C2&gt;5</f><v>1</v></c>"
                + "<c r=\"G2\" t=\"str\"><v>12E3</v></c>"
                + "<c r=\"H2\"><f>0.1+0.2</f><v>0.30000000000000004</v></c>");

        assertThat(SampleData.IMPORTER.read(new ByteArrayInputStream(file)).places().getFirst().payload().values())
                .contains("0901234567", "007", "TRUE", "12E3", "0.3");
    }

    @Test
    void readsErrorsOfFormulasAsEmptyAndDurationsBeyondADay() throws IOException {
        byte[] file = workbook("<c r=\"D2\" s=\"3\"><v>1.5</v></c>"
                + "<c r=\"E2\" t=\"str\"><f>VLOOKUP(1,A1,1)</f><v>#N/A</v></c>"
                + "<c r=\"F2\" t=\"str\"><f>\"#1\"</f><v>#1</v></c>");

        assertThat(SampleData.IMPORTER.read(new ByteArrayInputStream(file)).places().getFirst().payload())
                .containsEntry("Opens", "36:00")
                .containsEntry("Opened", "")
                .containsEntry("Negative", "#1");
    }

    @Test
    void readsTheFirstSheetThatIsNotHidden() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Workbook workbook = new Workbook(out, "test", "1.0")) {
            Worksheet lists = workbook.newWorksheet("Lists");
            lists.setVisibilityState(VisibilityState.HIDDEN);
            lists.value(0, 0, "Loại");
            Worksheet places = workbook.newWorksheet("Places");
            String[] cells = {"Id", "Name", "Point", "a", "A", "10,105"};
            for (int i = 0; i < cells.length; i++) {
                places.value(i / 3, i % 3, cells[i]);
            }
        }

        assertThat(SampleData.IMPORTER.read(new ByteArrayInputStream(out.toByteArray())).places())
                .extracting(Place::id).containsExactly("a");
    }

    @Test
    void readsFilesWithoutStylesThatSomeProgramsWrite() throws IOException {
        byte[] file = workbook("<c r=\"D2\"><v>45413</v></c>", false);

        assertThat(SampleData.IMPORTER.read(new ByteArrayInputStream(file)).places().getFirst().payload())
                .containsEntry("Opens", "45413");
    }

    @Test
    void refusesACellItCannotReadWithAMessage() throws IOException {
        byte[] file = workbook("<c r=\"D2\" t=\"d\"><v>2024-05-01T00:00:00</v></c>");

        assertThatExceptionOfType(ApiException.class)
                .isThrownBy(() -> SampleData.IMPORTER.read(new ByteArrayInputStream(file)))
                .withMessage("The .xlsx file cannot be read. Open it in Excel and save it again");
    }

    /** A workbook written by hand, for cells that the writer library cannot make. Style 1 is a date, 2 a time, 3 hours. */
    private static byte[] workbook(String cells) throws IOException {
        return workbook(cells, true);
    }

    private static byte[] workbook(String cells, boolean styles) throws IOException {
        String header = Stream.of("Id", "Name", "Point", "Opens", "Opened", "Negative", "Huge", "Error")
                .map(name -> "<c t=\"inlineStr\"><is><t>" + name + "</t></is></c>")
                .collect(Collectors.joining());
        String row = Stream.of("a", "A", "10,105")
                .map(value -> "<c t=\"inlineStr\"><is><t>" + value + "</t></is></c>")
                .collect(Collectors.joining());
        String main = "http://schemas.openxmlformats.org/spreadsheetml/2006/main";
        String relations = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
        Map<String, String> parts = Map.of(
                "[Content_Types].xml", "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                        + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                        + "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/"
                        + "vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>"
                        + "<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/"
                        + "vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>"
                        + "<Override PartName=\"/xl/styles.xml\" ContentType=\"application/"
                        + "vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/></Types>",
                "xl/workbook.xml", "<workbook xmlns=\"" + main + "\" xmlns:r=\"" + relations + "\"><sheets>"
                        + "<sheet name=\"Sheet1\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>",
                "xl/_rels/workbook.xml.rels",
                "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                        + "<Relationship Id=\"rId1\" Type=\"" + relations + "/worksheet\" Target=\"worksheets/sheet1.xml\"/>"
                        + "<Relationship Id=\"rId2\" Type=\"" + relations + "/styles\" Target=\"styles.xml\"/>"
                        + "</Relationships>",
                "xl/styles.xml", "<styleSheet xmlns=\"" + main + "\"><cellXfs count=\"4\"><xf numFmtId=\"0\"/>"
                        + "<xf numFmtId=\"14\" applyNumberFormat=\"1\"/><xf numFmtId=\"20\" applyNumberFormat=\"1\"/>"
                        + "<xf numFmtId=\"46\" applyNumberFormat=\"1\"/>"
                        + "</cellXfs></styleSheet>",
                "xl/worksheets/sheet1.xml", "<worksheet xmlns=\"" + main + "\"><sheetData><row r=\"1\">" + header
                        + "</row><row r=\"2\">" + row + cells + "</row></sheetData></worksheet>");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            for (Map.Entry<String, String> part : parts.entrySet()) {
                if (!styles && part.getKey().equals("xl/styles.xml")) {
                    continue;
                }
                zip.putNextEntry(new ZipEntry(part.getKey()));
                zip.write(part.getValue().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return out.toByteArray();
    }

    @ParameterizedTest
    @MethodSource
    void filesThatAreNotExcel(byte[] file) {
        assertThatExceptionOfType(ApiException.class).isThrownBy(() -> SampleData.IMPORTER.read(new ByteArrayInputStream(file)))
                .withMessage("The .xlsx file cannot be read. Open it in Excel and save it again");
    }
}
