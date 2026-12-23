package com.geosearch.dataset.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.geosearch.common.exception.ApiException;
import com.geosearch.common.exception.ErrorCode;
import com.geosearch.common.io.TableReader;
import com.geosearch.dataset.importer.PlaceImporter;
import com.geosearch.place.model.Place;
import com.geosearch.support.SampleData;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ImportFilesTest {

    private static final String HEADER = "Id,Name,Point\n";

    @TempDir
    private Path folder;

    private ImportFiles files(Path path) {
        return new ImportFiles(path.toString(), new PlaceImporter(SampleData.DIRECTORY, new TableReader.Limits(100, 10)));
    }

    private Path write(String name, String content) throws IOException {
        return Files.writeString(folder.resolve(name), content, StandardCharsets.UTF_8);
    }

    private static String name(ImportFiles.Read read, String id) {
        return read.places().get(id).stream().map(Place::name).findFirst().orElse(null);
    }

    @Test
    void readsEveryDataFileInNameOrderAndALaterOneWins() throws IOException {
        write("1-first.csv", HEADER + "a,Chợ Cũ,\"10,105\"\nb,Chợ Hai,\"10,105\"\n");
        write("2-second.json", "[{\"Id\": \"a\", \"Name\": \"Chợ Mới\", \"Point\": \"10,105\"}]");
        write("notes.txt", "not data");
        write("~$2-second.xlsx", "an Excel lock file");
        write(".hidden.csv", HEADER + "h,Ẩn,\"10,105\"\n");
        Files.createDirectory(folder.resolve("samples"));
        write("samples/sample.csv", HEADER + "s,Mẫu,\"10,105\"\n");

        ImportFiles.Read read = files(folder).read();

        assertThat(read.files()).containsExactly("1-first.csv", "2-second.json");
        assertThat(read.places()).containsOnlyKeys("a", "b");
        assertThat(name(read, "a")).isEqualTo("Chợ Mới");
        assertThat(read.error()).isNull();
    }

    @Test
    void aFileThatCannotBeReadKeepsWhatItHadAndIsReported() throws IOException {
        write("good.csv", HEADER + "a,Chợ Một,\"10,105\"\n");
        Path changing = write("changing.csv", HEADER + "b,Chợ Hai,\"10,105\"\n");
        ImportFiles imports = files(folder);
        imports.read();

        Files.writeString(changing, "Id\nb\n");
        write("new.csv", "not,a,place,file\n1,2,3,4\n");
        ImportFiles.Read read = imports.read();

        assertThat(name(read, "b")).isEqualTo("Chợ Hai");
        assertThat(read.files()).containsExactly("changing.csv", "good.csv");
        assertThat(read.error()).contains("changing.csv").contains("new.csv");
        assertThat(read.skipped()).extracting(PlaceImporter.Skipped::row).containsOnly(0);
    }

    @Test
    void rowsThatCannotBeUsedNameTheirFile() throws IOException {
        write("places.csv", HEADER + "a,,\"10,105\"\nb,Chợ Hai,\"10,105\"\n");

        assertThat(files(folder).read().skipped()).singleElement()
                .satisfies(row -> assertThat(row.reason()).startsWith("places.csv: "));
    }

    @Test
    void failsWhenNoFileCanBeRead() throws IOException {
        write("bad.csv", "not,a,place,file\n1,2,3,4\n");

        assertThatThrownBy(() -> files(folder).read()).isInstanceOf(ApiException.class).hasMessageStartingWith("bad.csv");
    }

    @Test
    void aMissingFolderHasNothingButAMissingFileIsAnError() {
        assertThat(files(folder.resolve("import")).read().places()).isEmpty();
        assertThatThrownBy(() -> files(folder.resolve("places.xlsx")).read())
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.SOURCE_UNAVAILABLE));
    }

    @Test
    void readsOneConfiguredFile() throws IOException {
        Path file = write("export.csv", HEADER + "a,Chợ Một,\"10,105\"\n");

        assertThat(files(file).read().files()).containsExactly("export.csv");
    }
}
