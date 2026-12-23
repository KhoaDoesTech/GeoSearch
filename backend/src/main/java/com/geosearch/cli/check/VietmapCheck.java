package com.geosearch.cli.check;

import com.geosearch.cli.config.Settings;
import com.geosearch.cli.support.Program;
import com.geosearch.vietmap.client.VietmapClient;
import com.geosearch.vietmap.config.VietmapProperties;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.net.URI;
import java.util.Map;

/** Whether VietMap can be searched. Only asks it when the user wants that, because it counts for the quota. */
public final class VietmapCheck {

    private static final String TOPIC = "VietMap";
    private static final String QUERY = "ho chi minh";

    private final Settings settings;
    private final Report report;

    public VietmapCheck(Settings settings, Report report) {
        this.settings = settings;
        this.report = report;
    }

    /** @param ask whether to send one search */
    public void run(boolean ask) {
        settings.vietmap().ifPresent(vietmap -> {
            if (!isWebAddress(vietmap.baseUrl())) {
                report.problem(TOPIC, "GEOSEARCH_VIETMAP_BASE_URL is no web address: " + vietmap.baseUrl(),
                        "Remove it, unless your network has a gateway for VietMap");
            } else if (!vietmap.enabled()) {
                report.warning(TOPIC, "No key: only your own places are searched",
                        "Set VIETMAP_API_KEY to add the results of VietMap");
            } else if (ask) {
                ask(vietmap);
            } else {
                report.ok(TOPIC, "The key is set. To try it: " + Program.call("check --vietmap"));
            }
        });
    }

    private void ask(VietmapProperties vietmap) {
        VietmapClient.Response response =
                new VietmapClient(vietmap, new SimpleMeterRegistry()).search(QUERY, null, Map.of()).join();
        if (response.error() == null) {
            report.ok(TOPIC, "The key works");
        } else {
            report.problem(TOPIC, response.error(),
                    "Check VIETMAP_API_KEY, its quota, and whether this machine reaches " + vietmap.baseUrl());
        }
    }

    private static boolean isWebAddress(String text) {
        try {
            URI address = URI.create(text);
            return address.getHost() != null && address.getScheme() != null && address.getScheme().startsWith("http");
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
