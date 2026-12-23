package com.geosearch.cli.command;

import com.geosearch.cli.support.Terminal;
import java.io.IOException;
import java.util.Properties;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;
import picocli.CommandLine.Command;
import picocli.CommandLine.IVersionProvider;

@Command(name = "version", header = "Shows the version of this program.")
class VersionCommand implements Runnable {

    private final Terminal terminal;

    VersionCommand(Terminal terminal) {
        this.terminal = terminal;
    }

    /** The version of the build, which the server shows too. */
    static class Version implements IVersionProvider {

        @Override
        public String[] getVersion() {
            return new String[] {"GeoSearch " + number() + " (Java " + Runtime.version().feature() + ")"};
        }

        private static String number() {
            try {
                Properties build =
                        PropertiesLoaderUtils.loadProperties(new ClassPathResource("META-INF/build-info.properties"));
                return build.getProperty("build.version");
            } catch (IOException e) {
                // Without a build by Maven, as an IDE may start it.
                return "dev";
            }
        }
    }

    @Override
    public void run() {
        terminal.out().println(new Version().getVersion()[0]);
    }
}
