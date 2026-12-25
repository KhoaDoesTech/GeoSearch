package com.geosearch.cli.support;

import com.geosearch.cli.config.Settings;
import java.io.File;

/** How the user calls the commands, so that every command in a message can be typed as it is shown. */
public final class Program {

    private static final String NAME =
            System.getenv().getOrDefault(Settings.OF_THE_SCRIPTS + "NAME", nameFor(System.getProperty("java.class.path")));

    private Program() {
    }

    /** A JAR that runs on its own is the whole class path. A container has the command {@code geosearch}. */
    static String nameFor(String classPath) {
        if (!classPath.endsWith(".jar") || classPath.contains(File.pathSeparator)) {
            return "geosearch";
        }
        return "java -jar " + (classPath.contains(" ") ? '"' + classPath + '"' : classPath);
    }

    /** Such as {@code .\geosearch.cmd}, set by the scripts, or {@code java -jar geosearch.jar}. */
    public static String name() {
        return NAME;
    }

    /** @param arguments such as {@code check --vietmap} */
    public static String call(String arguments) {
        return NAME + " " + arguments;
    }
}
