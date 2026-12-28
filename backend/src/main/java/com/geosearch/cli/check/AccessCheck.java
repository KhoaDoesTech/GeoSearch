package com.geosearch.cli.check;

import com.geosearch.cli.client.GeoSearchClient;
import com.geosearch.cli.config.Settings;
import com.geosearch.cli.support.CommandFailedException;
import com.geosearch.common.config.ApiProperties;
import com.geosearch.common.config.Program;
import com.geosearch.dataset.dto.DatasetStatusResponse;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.channels.ServerSocketChannel;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.springframework.boot.web.server.autoconfigure.ServerProperties;

/** Whether the server can listen, and who can then do what. */
public final class AccessCheck {

    private static final String PORT = "Port";
    private static final String DATA = "Data";
    private static final String ACCESS = "Access";
    /** The program on the port may be another one, which never answers. */
    private static final Duration ANSWER_TIME = Duration.ofSeconds(5);
    /** Shorter keys can be guessed. */
    private static final int MIN_KEY_LENGTH = 16;
    private static final String ALL_ORIGINS = "*";

    private final Settings settings;
    private final Report report;

    public AccessCheck(Settings settings, Report report) {
        this.settings = settings;
        this.report = report;
    }

    /** @return whether GeoSearch is running with these settings */
    public boolean run() {
        ServerProperties server = settings.server().orElse(null);
        if (server == null) {
            return false;
        }
        boolean running = checkPort(server);
        settings.api().ifPresent(api -> {
            checkKey(api, server.getAddress());
            checkOrigins(api);
        });
        return running;
    }

    private boolean checkPort(ServerProperties server) {
        int port = settings.port();
        InetSocketAddress address;
        try {
            address = server.getAddress() == null
                    ? new InetSocketAddress(port)
                    : new InetSocketAddress(server.getAddress(), port);
        } catch (IllegalArgumentException e) {
            report.problem(PORT, "GEOSEARCH_PORT: " + port + " is no port", "Use a number from 1 to 65535");
            return false;
        }
        // Opened as the server opens it, so the answer is the same.
        try (ServerSocketChannel channel = ServerSocketChannel.open()) {
            channel.bind(address);
            report.ok(PORT, port + " is free");
            return false;
        } catch (IOException e) {
            return checkUsed(port, e);
        }
    }

    private boolean checkUsed(int port, IOException error) {
        try {
            DatasetStatusResponse status =
                    new GeoSearchClient(settings.localUrl(), "", note -> { }).status(ANSWER_TIME).value();
            report.ok(PORT, "GeoSearch is running on " + port);
            if (status.syncError() != null) {
                report.problem(DATA, "The server could not read all of its data: " + status.syncError(),
                        "Correct this, then run: " + Program.call("sync") + ". Only a change of the settings needs a new start");
            }
            return true;
        } catch (CommandFailedException e) {
            report.problem(PORT, "The server cannot listen on " + port + ": " + error.getMessage(),
                    "Stop the program that uses it, or set another GEOSEARCH_PORT. SERVER_ADDRESS, when set, must be "
                            + "an address of this machine");
            return false;
        }
    }

    private void checkKey(ApiProperties api, InetAddress address) {
        String key = api.adminKey().strip();
        boolean local = address != null && address.isLoopbackAddress();
        if (key.isEmpty() && local) {
            report.ok(ACCESS, "No admin key. Only this machine reaches the server");
        } else if (key.isEmpty()) {
            report.warning(ACCESS, "No admin key: everyone who reaches the server can change its data",
                    "Set GEOSEARCH_ADMIN_KEY before other machines can reach it");
        } else if (!StandardCharsets.US_ASCII.newEncoder().canEncode(key)) {
            report.problem(ACCESS, "The admin key has letters that programs cannot send",
                    "Use letters without accents and digits in GEOSEARCH_ADMIN_KEY");
        } else if (key.length() < MIN_KEY_LENGTH) {
            report.warning(ACCESS, "The admin key is short, it has " + key.length() + " characters",
                    "Use a long random GEOSEARCH_ADMIN_KEY, for example from: openssl rand -hex 32");
        } else {
            report.ok(ACCESS, "Changes need the admin key");
        }
    }

    private void checkOrigins(ApiProperties api) {
        for (String origin : api.allowedOrigins()) {
            if (!origin.equals(ALL_ORIGINS) && !isOrigin(origin)) {
                report.problem(ACCESS, "GEOSEARCH_ALLOWED_ORIGINS: " + origin + " is no origin and allows nothing",
                        "Write it as https://app.example.com, without a path");
            }
        }
        if (!api.allowedOrigins().isEmpty() && !api.adminKeyRequired()) {
            report.warning(ACCESS, "Web pages on " + String.join(", ", api.allowedOrigins()) + " can change the data "
                    + "without a key", "Set GEOSEARCH_ADMIN_KEY together with GEOSEARCH_ALLOWED_ORIGINS");
        }
    }

    private static boolean isOrigin(String origin) {
        try {
            URI address = URI.create(origin);
            // Any scheme: the pages of an app on a phone can have one of their own, as capacitor://localhost.
            return address.getScheme() != null && address.getRawAuthority() != null && address.getUserInfo() == null
                    && address.getPath().replace("/", "").isEmpty()
                    && address.getQuery() == null && address.getFragment() == null;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
