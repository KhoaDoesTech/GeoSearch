package com.geosearch.cli.check;

import com.geosearch.cli.support.Terminal;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

/** Shows what a check found, line by line, because a database that is not reachable can take a while. */
public final class Report {

    private static final int LEVEL_WIDTH = 9;
    private static final int TOPIC_WIDTH = 11;

    private final Terminal terminal;
    private final Map<Level, Integer> counts = new EnumMap<>(Level.class);

    private enum Level {
        OK("green"), WARNING("yellow"), PROBLEM("red");

        private final String color;

        Level(String color) {
            this.color = color;
        }
    }

    public Report(Terminal terminal) {
        this.terminal = terminal;
    }

    public void ok(String topic, String finding) {
        add(Level.OK, topic, finding, null);
    }

    /** The server starts, but may not do what is wanted. */
    public void warning(String topic, String finding, String advice) {
        add(Level.WARNING, topic, finding, advice);
    }

    /** The server does not start, or something does not work. */
    public void problem(String topic, String finding, String advice) {
        add(Level.PROBLEM, topic, finding, advice);
    }

    private void add(Level level, String topic, String finding, String advice) {
        counts.merge(level, 1, Integer::sum);
        String padded = " ".repeat(LEVEL_WIDTH - level.name().length());
        terminal.out().printf("%s%s%-" + TOPIC_WIDTH + "s%s%n",
                terminal.ansi().string("@|" + level.color + " " + level + "|@"), padded, topic,
                Terminal.printable(finding));
        if (advice != null) {
            terminal.out().println(" ".repeat(LEVEL_WIDTH + TOPIC_WIDTH) + Terminal.printable(advice));
        }
    }

    /** @return whether there is no problem */
    public boolean finish() {
        int problems = counts.getOrDefault(Level.PROBLEM, 0);
        int warnings = counts.getOrDefault(Level.WARNING, 0);
        terminal.out().println();
        terminal.out().println(problems == 0 && warnings == 0
                ? "Everything is fine"
                : String.format(Locale.ROOT, "Problems: %d, warnings: %d", problems, warnings));
        return problems == 0;
    }
}
