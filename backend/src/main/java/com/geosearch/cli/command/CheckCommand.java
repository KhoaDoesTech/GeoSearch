package com.geosearch.cli.command;

import com.geosearch.cli.check.AccessCheck;
import com.geosearch.cli.check.DataCheck;
import com.geosearch.cli.check.Report;
import com.geosearch.cli.check.SettingsCheck;
import com.geosearch.cli.check.VietmapCheck;
import com.geosearch.cli.config.Settings;
import java.io.IOException;
import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

@Command(name = "check",
        header = "Checks the settings, the port, the data and the folders, and says what to repair. Changes nothing.",
        description = {
            "Run it after a change of .env and before the server starts. The exit code is 1 when there is a problem, "
                    + "and 0 when there are only warnings.",
            "",
            "It reads all data once, so next to a running server it needs as much memory again. Keys and passwords are "
                    + "never shown."})
class CheckCommand implements Callable<Integer> {

    private final Tool tool;

    @Option(names = "--vietmap", description = "Also try the VietMap key with one search, which counts for its quota")
    private boolean vietmap;

    CheckCommand(Tool tool) {
        this.tool = tool;
    }

    @Override
    public Integer call() throws IOException {
        Settings settings = tool.settings().get();
        Report report = new Report(tool.terminal());
        new SettingsCheck(settings, report).run();
        boolean running = new AccessCheck(settings, report).run();
        new VietmapCheck(settings, report).run(vietmap);
        if (settings.dataset().isPresent()) {
            new DataCheck(settings, report).run(running);
        }
        return report.finish() ? 0 : 1;
    }
}
