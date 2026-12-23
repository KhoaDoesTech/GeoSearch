package com.geosearch;

import com.geosearch.cli.CommandLineTool;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/** Starts the server, or runs a command when the arguments name one, such as {@code check}. */
@SpringBootApplication
@ConfigurationPropertiesScan
public class GeoSearchApplication {

    public static void main(String[] args) {
        String[] arguments = CommandLineTool.arguments(args);
        if (CommandLineTool.isCommand(arguments)) {
            System.exit(CommandLineTool.run(arguments));
        }
        SpringApplication.run(GeoSearchApplication.class, arguments);
    }
}
