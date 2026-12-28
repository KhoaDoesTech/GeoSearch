package com.geosearch.cli.command;

import com.geosearch.cli.client.ServerException;
import com.geosearch.cli.support.CommandFailedException;
import com.geosearch.cli.support.Terminal;
import com.geosearch.common.config.Program;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.HelpCommand;
import picocli.CommandLine.ParameterException;
import picocli.CommandLine.ScopeType;
import picocli.CommandLine.Spec;
import picocli.CommandLine.UnmatchedArgumentException;

/** The list of commands. How errors are shown and which exit codes there are is the same for all of them. */
@Command(name = "geosearch", scope = ScopeType.INHERIT, mixinStandardHelpOptions = true,
        versionProvider = VersionCommand.Version.class, sortOptions = false,
        header = "Checks, loads and manages GeoSearch.",
        description = {"Without a command it starts the server. More about one of them:",
            "  ${COMMAND-NAME} help <command>"},
        synopsisHeading = "%nUsage: ", descriptionHeading = "%n", parameterListHeading = "%nArguments:%n",
        optionListHeading = "%nOptions:%n", commandListHeading = "%nCommands:%n",
        exitCodeListHeading = "%nExit codes:%n",
        exitCodeList = {"0:Done", "1:Failed, or problems were found", "2:Wrong usage, nothing was done"})
public class GeoSearchCommand implements Runnable {

    @Spec
    private CommandLine.Model.CommandSpec spec;

    public static CommandLine commandLine(Tool tool) {
        Terminal terminal = tool.terminal();
        return new CommandLine(new GeoSearchCommand())
                .setCommandName(Program.name())
                .addSubcommand(new CheckCommand(tool))
                .addSubcommand(new StopCommand(tool))
                .addSubcommand(new ValidateCommand(tool))
                .addSubcommand(new ImportCommand(tool))
                .addSubcommand(new DeleteCommand(tool))
                .addSubcommand(new SyncCommand(tool))
                .addSubcommand(new StatusCommand(tool))
                .addSubcommand(new SearchCommand(tool))
                .addSubcommand(new VersionCommand(terminal))
                .addSubcommand(new HelpCommand())
                .setColorScheme(CommandLine.Help.defaultColorScheme(terminal.ansi()))
                .setOut(terminal.out())
                .setErr(terminal.err())
                .setParameterExceptionHandler((error, args) -> wrongUsage(error, terminal))
                .setExecutionExceptionHandler((error, command, parsed) -> failed(error, parsed, terminal));
    }

    /** Only an option such as {@code -h}, which was handled before. */
    @Override
    public void run() {
        spec.commandLine().usage(spec.commandLine().getOut());
    }

    private static int wrongUsage(ParameterException error, Terminal terminal) {
        CommandLine command = error.getCommandLine();
        terminal.err().println(error.getMessage());
        UnmatchedArgumentException.printSuggestions(error, terminal.err());
        terminal.err().println("Try: " + command.getCommandSpec().qualifiedName() + " --help");
        return CommandLine.ExitCode.USAGE;
    }

    private static int failed(Exception error, CommandLine.ParseResult parsed, Terminal terminal) {
        if (!(error instanceof CommandFailedException)) {
            terminal.err().println("Unexpected error, please report it: " + error);
            error.printStackTrace(terminal.err());
            return CommandLine.ExitCode.SOFTWARE;
        }
        if (error instanceof ServerException refused && refused.body() != null
                && parsed.subcommand().hasMatchedOption(ServerOptions.JSON)) {
            terminal.out().println(refused.body());
        }
        terminal.err().println(error.getMessage());
        return CommandLine.ExitCode.SOFTWARE;
    }
}
