package com.geosearch.support;

import com.geosearch.dataset.importer.PlaceImporter;
import com.geosearch.geography.service.AdminDirectory;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.core.io.ClassPathResource;

/** 108 made-up places, with the columns Id, Name, Address and Point. */
public final class SampleData {

    /** Loaded once, because reading its files takes a moment. */
    public static final AdminDirectory DIRECTORY = new AdminDirectory();
    public static final PlaceImporter IMPORTER = new PlaceImporter(DIRECTORY);

    private SampleData() {
    }

    public static PlaceImporter.Result load() throws IOException {
        try (InputStream in = open()) {
            return read(in.readAllBytes());
        }
    }

    /** Reads a file with this content. */
    public static PlaceImporter.Result read(byte[] content) {
        return with(content, IMPORTER::read);
    }

    public static PlaceImporter.Result read(String content) {
        return read(content.getBytes(StandardCharsets.UTF_8));
    }

    public static PlaceImporter.Result readJson(String content) {
        return with(content.getBytes(StandardCharsets.UTF_8), IMPORTER::readJson);
    }

    public interface FileUse<T> {
        T with(Path file) throws IOException;
    }

    /** Fails when the file is still open afterwards, at least on Windows. */
    public static <T> T with(byte[] content, FileUse<T> use) {
        try {
            Path file = Files.createTempFile("geosearch-test-", ".tmp");
            try {
                Files.write(file, content);
                return use.with(file);
            } finally {
                Files.delete(file);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static InputStream open() throws IOException {
        return new ClassPathResource("places-demo.xlsx").getInputStream();
    }
}
