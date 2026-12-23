package com.geosearch.cli.command;

import com.geosearch.cli.client.GeoSearchClient;
import com.geosearch.cli.config.Settings;
import java.net.URI;
import java.net.URISyntaxException;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.ParameterException;
import picocli.CommandLine.Spec;

/** The options of the commands that call a running server. */
class ServerOptions {

    static final String JSON = "--json";

    @Spec(Spec.Target.MIXEE)
    private CommandSpec command;

    @Option(names = "--url", paramLabel = "<address>",
            description = "Address of the server. Default: this machine, with the port in GEOSEARCH_PORT")
    private String url;

    @Option(names = JSON, description = "Print the JSON answers of the server as they are, one per line")
    private boolean json;

    boolean json() {
        return json;
    }

    GeoSearchClient client(Tool tool) {
        Settings settings = tool.settings().get();
        return new GeoSearchClient(url == null ? settings.localUrl() : checkedUrl(), settings.adminKey(),
                tool.terminal().err()::println);
    }

    private String checkedUrl() {
        try {
            URI address = new URI(url);
            boolean web = "http".equalsIgnoreCase(address.getScheme()) || "https".equalsIgnoreCase(address.getScheme());
            if (web && address.getHost() != null && address.getUserInfo() == null && address.getQuery() == null
                    && address.getFragment() == null) {
                // The address of the API is as good as that of the server.
                return url.replaceFirst("(/api/v1)?/*$", "");
            }
        } catch (URISyntaxException e) {
            // Refused below.
        }
        throw new ParameterException(command.commandLine(),
                "--url needs an address such as http://localhost:8080 or https://geosearch.example.com");
    }
}
