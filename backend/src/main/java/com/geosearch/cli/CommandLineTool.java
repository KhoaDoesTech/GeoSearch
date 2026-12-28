package com.geosearch.cli;

import com.geosearch.cli.command.GeoSearchCommand;
import com.geosearch.cli.command.Tool;
import com.geosearch.cli.config.Settings;
import com.geosearch.cli.support.Terminal;
import com.geosearch.common.config.EnvFile;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import org.springframework.boot.logging.LogLevel;
import org.springframework.boot.logging.LoggingSystem;

/** The commands of GeoSearch, in the program of the server. They need no Spring context, so they start quickly. */
public final class CommandLineTool {

    /**
     * Set by geosearch.cmd. The Java launcher of Windows reads arguments in the old code page of the system, which has
     * no "ạ" or "ộ", but Java reads variables as they are.
     */
    private static final String ARGUMENTS = EnvFile.OF_THE_SCRIPTS + "ARGS";
    /** Set by the scripts, which change to the folder of the installation: where the user called them. */
    private static final String FOLDER = EnvFile.OF_THE_SCRIPTS + "DIR";
    private static final Pattern ARGUMENT = Pattern.compile("(?:[^\\s\"]|\"[^\"]*\"?)+");
    private static final Set<String> OPTIONS_OF_THE_TOOL = Set.of("-h", "--help", "-V", "--version");

    private CommandLineTool() {
    }

    /** The arguments as the user typed them. */
    public static String[] arguments(String[] args) {
        return arguments(args, System.getenv());
    }

    static String[] arguments(String[] args, Map<String, String> environment) {
        String typed = environment.get(ARGUMENTS);
        return typed == null
                ? args
                : ARGUMENT.matcher(typed).results()
                        .map(MatchResult::group)
                        .map(argument -> argument.replace("\"", ""))
                        .toArray(String[]::new);
    }

    /** Options alone are those of the server, such as {@code --server.port=9000}. */
    public static boolean isCommand(String[] args) {
        return args.length > 0 && (!args[0].startsWith("--") || OPTIONS_OF_THE_TOOL.contains(args[0]));
    }

    /** @return the exit code */
    public static int run(String[] args) {
        // What the classes of the server log is for its log files. The commands say themselves what is wrong.
        LoggingSystem.get(CommandLineTool.class.getClassLoader())
                .setLogLevel(LoggingSystem.ROOT_LOGGER_NAME, LogLevel.OFF);
        Path folder = Path.of(System.getenv().getOrDefault(FOLDER, ""));
        return GeoSearchCommand.commandLine(new Tool(Terminal.system(), Settings::load, folder)).execute(args);
    }
}
