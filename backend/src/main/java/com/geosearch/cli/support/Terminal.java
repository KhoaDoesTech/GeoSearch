package com.geosearch.cli.support;

import com.geosearch.common.util.TextNormalizer;
import java.io.Console;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.FilterWriter;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.io.Writer;
import java.nio.charset.Charset;
import java.nio.charset.CharsetEncoder;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import picocli.CommandLine.Help.Ansi;

/**
 * Where the commands write: results to {@code out}, everything else to {@code err}, so that results can be passed on.
 *
 * @param interactive whether a person is watching, and not a file or another program
 */
public record Terminal(PrintWriter out, PrintWriter err, boolean interactive) {

    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");
    private static final String GAP = "  ";

    /** Files and pipes get UTF-8, a console what it can show. */
    public static Terminal system() {
        boolean interactive = isInteractive();
        return new Terminal(
                writer(FileDescriptor.out, interactive ? charset("stdout.encoding") : StandardCharsets.UTF_8),
                writer(FileDescriptor.err, interactive ? charset("stderr.encoding") : StandardCharsets.UTF_8),
                interactive);
    }

    private static boolean isInteractive() {
        Console console = System.console();
        if (console == null) {
            return false;
        }
        try {
            // From Java 22 there always is a console, which then tells.
            return (boolean) Console.class.getMethod("isTerminal").invoke(console);
        } catch (ReflectiveOperationException e) {
            return true;
        }
    }

    private static Charset charset(String property) {
        return Charset.forName(System.getProperty(property, "UTF-8"), StandardCharsets.UTF_8);
    }

    private static PrintWriter writer(FileDescriptor target, Charset charset) {
        return new PrintWriter(writer(new OutputStreamWriter(new FileOutputStream(target), charset), charset), true);
    }

    /** Colors only for a person, and never when the variable NO_COLOR is set. */
    public Ansi ansi() {
        return Ansi.valueOf(interactive && Ansi.AUTO.enabled());
    }

    /** Old code pages have no Vietnamese letters: "Phở" is then shown as "Pho" and not as "Ph?". */
    static Writer writer(Writer target, Charset charset) {
        CharsetEncoder encoder = charset.newEncoder();
        if (encoder.canEncode('ạ')) {
            return target;
        }
        return new FilterWriter(target) {
            @Override
            public void write(int c) throws IOException {
                if (encoder.canEncode((char) c)) {
                    out.write(c);
                } else {
                    out.write(TextNormalizer.removeAccents(Character.toString(c)));
                }
            }

            @Override
            public void write(char[] text, int offset, int length) throws IOException {
                for (int i = offset; i < offset + length; i++) {
                    write(text[i]);
                }
            }

            @Override
            public void write(String text, int offset, int length) throws IOException {
                write(text.toCharArray(), offset, length);
            }
        };
    }

    /** A line that the next one replaces, only for a person who waits. */
    public void progress(String text) {
        if (interactive) {
            err.print(text);
            err.flush();
        }
    }

    public void endProgress(String text) {
        progress("\r" + " ".repeat(text.length()) + "\r");
    }

    /** Rows of the same length in aligned columns. */
    public void table(List<List<String>> rows) {
        if (rows.isEmpty()) {
            return;
        }
        List<List<String>> cells = rows.stream().map(row -> row.stream().map(Terminal::printable).toList()).toList();
        int[] widths = IntStream.range(0, rows.getFirst().size())
                .map(column -> cells.stream().mapToInt(row -> row.get(column).length()).max().orElse(0))
                .toArray();
        for (List<String> row : cells) {
            StringBuilder line = new StringBuilder();
            for (int i = 0; i < widths.length; i++) {
                line.append(row.get(i)).append(" ".repeat(widths[i] - row.get(i).length())).append(GAP);
            }
            out.println(line.toString().stripTrailing());
        }
    }

    /** Data can hold anything: line breaks would break the table, and control characters could steer the terminal. */
    public static String printable(String text) {
        return CONTROL.matcher(Normalizer.normalize(text, Normalizer.Form.NFC)).replaceAll(" ");
    }
}
