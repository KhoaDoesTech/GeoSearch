package com.geosearch.common.io;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import com.geosearch.common.exception.ApiException;
import com.geosearch.support.SampleData;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;

class ExcelLimitsTest {

    private static final int PART = 600_000;

    /** A part that unpacks to {@link #PART} bytes and is only then found to be broken. */
    private static byte[] brokenParts(int count) throws IOException {
        byte[] part = ("<a>" + " ".repeat(PART) + "<<").getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            for (int i = 0; i < count; i++) {
                zip.putNextEntry(new ZipEntry("part" + i + ".xml"));
                zip.write(part);
            }
        }
        return out.toByteArray();
    }

    private static void check(byte[] file) {
        SampleData.with(file, path -> {
            ExcelLimits.check(path, 2 * PART);
            return null;
        });
    }

    @Test
    void partsThatAreNotXmlCountForTheLimitToo() throws IOException {
        byte[] one = brokenParts(1);
        byte[] three = brokenParts(3);

        assertThatCode(() -> check(one)).doesNotThrowAnyException();
        assertThatExceptionOfType(ApiException.class).isThrownBy(() -> check(three))
                .withMessageContaining("unpacks to more data");
    }
}
