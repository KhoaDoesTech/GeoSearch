package com.geosearch.cli.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.io.Writer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

class TerminalTest {

    private final StringWriter out = new StringWriter();
    private final StringWriter err = new StringWriter();

    @Test
    void anOldCodePageGetsLettersWithoutAccents() throws IOException {
        try (Writer writer = Terminal.writer(out, Charset.forName("windows-1252"))) {
            writer.write("Phở Bò, Đặc sản 1.234 €\n");
        }

        assertThat(out).hasToString("Pho Bò, Dac san 1.234 €\n");
    }

    @Test
    void utf8KeepsEveryLetter() throws IOException {
        try (Writer writer = Terminal.writer(out, StandardCharsets.UTF_8)) {
            writer.write("Phở 😀");
        }

        assertThat(out).hasToString("Phở 😀");
    }

    @Test
    void alignsColumnsAndDropsControlCharacters() {
        terminal(false).table(List.of(List.of("Id", "Name"), List.of("long-id", "Pho\u0309\u001b[2J\nx")));

        assertThat(out.toString().lines()).containsExactly("Id       Name", "long-id  Phỏ [2J x");
    }

    @Test
    void showsProgressOnlyToAPerson() {
        terminal(false).progress("Sending");
        assertThat(err).hasToString("");

        terminal(true).progress("Sending");
        assertThat(err).hasToString("Sending");
        assertThat(terminal(false).ansi().enabled()).isFalse();
    }

    private Terminal terminal(boolean interactive) {
        return new Terminal(new PrintWriter(out, true), new PrintWriter(err, true), interactive);
    }
}
