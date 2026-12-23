package com.geosearch.support;

import com.geosearch.common.io.TableReader;
import com.geosearch.dataset.importer.PlaceImporter;
import com.geosearch.geography.service.AdminDirectory;
import java.io.IOException;
import java.io.InputStream;
import org.springframework.core.io.ClassPathResource;

/** 108 made-up places, with the columns Id, Name, Address and Point. */
public final class SampleData {

    /** Loaded once, because reading its files takes a moment. */
    public static final AdminDirectory DIRECTORY = new AdminDirectory();
    public static final PlaceImporter IMPORTER = new PlaceImporter(DIRECTORY, TableReader.Limits.NONE);

    private SampleData() {
    }

    public static PlaceImporter.Result load() throws IOException {
        return IMPORTER.read(open());
    }

    public static InputStream open() throws IOException {
        return new ClassPathResource("places-demo.xlsx").getInputStream();
    }
}
