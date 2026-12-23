package com.geosearch.cli.command;

import com.geosearch.cli.config.Settings;
import com.geosearch.cli.support.Terminal;
import java.nio.file.Path;
import java.util.function.Supplier;

/**
 * What every command works with.
 *
 * @param settings read when a command needs them
 * @param folder of the user, that relative files start from. The folder of the program is that of the installation
 */
public record Tool(Terminal terminal, Supplier<Settings> settings, Path folder) {
}
