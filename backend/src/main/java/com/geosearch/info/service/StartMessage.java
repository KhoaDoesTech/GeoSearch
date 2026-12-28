package com.geosearch.info.service;

import com.geosearch.common.config.EnvFile;
import com.geosearch.common.config.LocalUrl;
import com.geosearch.common.config.Program;
import com.geosearch.common.config.ServerProcess;
import com.geosearch.vietmap.config.VietmapProperties;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

/**
 * Logs which settings count, the addresses to open once the server runs, and how to stop it, so that nobody has to look
 * them up.
 */
@Component
class StartMessage {

    private static final Logger log = LoggerFactory.getLogger(StartMessage.class);

    private final Environment environment;
    private final VietmapProperties vietmap;
    private final boolean page;
    private final boolean apiDocs;

    StartMessage(Environment environment, VietmapProperties vietmap,
            @Value("classpath:/static/index.html") Resource page,
            @Value("${spring.web.resources.add-mappings}") boolean pageEnabled,
            @Value("${springdoc.api-docs.enabled}") boolean apiDocs) {
        this.environment = environment;
        this.vietmap = vietmap;
        this.page = pageEnabled && page.exists();
        this.apiDocs = apiDocs;
    }

    @EventListener(ApplicationReadyEvent.class)
    void write() {
        // Only known now when the server chose a free port itself.
        String port = environment.getProperty("local.server.port");
        if (port == null) {
            return;
        }
        EnvFile env = EnvFile.ofThisProgram();
        log.info("Settings:  {}", env.describe());
        env.mistake().ifPresent(mistake -> log.warn("{} is not read. {}", mistake.file(), mistake.advice()));
        String server = LocalUrl.of(environment, port);
        if (page) {
            log.info("Web page:  {}", server);
        }
        log.info("API:       {}/api/v1/autocomplete?text=nha+thuoc", server);
        if (apiDocs) {
            log.info("API docs:  {}/scalar", server);
        }
        if (!vietmap.enabled()) {
            log.info("VietMap is off. Get a key at https://maps.vietmap.vn/console-v2/register, set VIETMAP_API_KEY in "
                    + ".env and restart.");
        }
        ServerProcess.of(environment, Integer.parseInt(port)).ifPresent(process -> offerToStop(process, port));
    }

    private static void offerToStop(ServerProcess process, String port) {
        try {
            process.write();
            log.info("Stop:      Ctrl+C here, or in another window in the same folder: {}", Program.call("stop --port " + port));
        } catch (IOException e) {
            log.debug("The command stop will not find this server", e);
        }
    }
}
