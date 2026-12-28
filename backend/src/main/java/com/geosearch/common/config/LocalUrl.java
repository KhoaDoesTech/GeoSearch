package com.geosearch.common.config;

import org.springframework.core.env.PropertyResolver;

/** Where the server answers on its own machine, which is not localhost when it only listens on another address. */
public final class LocalUrl {

    private LocalUrl() {
    }

    public static String of(PropertyResolver settings, String port) {
        String host = settings.getProperty("server.address", "");
        boolean everywhere = host.isBlank() || host.equals("0.0.0.0") || host.equals("::");
        return "http://" + (everywhere ? "localhost" : host.contains(":") ? "[" + host + "]" : host) + ":" + port;
    }
}
