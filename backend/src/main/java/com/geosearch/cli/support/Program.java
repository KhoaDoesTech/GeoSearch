package com.geosearch.cli.support;

import com.geosearch.cli.config.Settings;

/** How the user calls the commands, so that every command in a message can be typed as it is shown. */
public final class Program {

    private static final String NAME =
            System.getenv().getOrDefault(Settings.OF_THE_SCRIPTS + "NAME", "geosearch");

    private Program() {
    }

    /** Such as {@code .\geosearch.cmd}, set by the scripts. A container has the command {@code geosearch}. */
    public static String name() {
        return NAME;
    }

    /** @param arguments such as {@code check --vietmap} */
    public static String call(String arguments) {
        return NAME + " " + arguments;
    }
}
