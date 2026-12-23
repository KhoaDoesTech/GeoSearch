package com.geosearch.info.controller;

import com.geosearch.common.config.ApiProperties;
import com.geosearch.common.config.WebConfig;
import com.geosearch.info.dto.InfoResponse;
import com.geosearch.vietmap.config.VietmapProperties;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.info.BuildProperties;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Tells clients, such as the web page, what they can offer to the user. Never tells a key. */
@RestController
@RequestMapping(path = WebConfig.API + "/info", version = WebConfig.V1)
@Tag(name = "Info", description = "Version and setup of the server")
public class InfoController {

    /** Without a build by Maven, as an IDE may start it. */
    private static final String NO_BUILD = "dev";

    private final InfoResponse info;

    public InfoController(Optional<BuildProperties> build, VietmapProperties vietmap, ApiProperties api,
            @Value("${springdoc.api-docs.enabled}") boolean apiDocs) {
        this.info = new InfoResponse(build.map(BuildProperties::getVersion).orElse(NO_BUILD), vietmap.enabled(),
                api.adminKeyRequired(), apiDocs);
    }

    @Operation(operationId = "getInfo", summary = "About this server", description = """
            The version, and what is set up. It only changes with a restart, so ask once, for example to show a field \
            for the admin key only when one is needed.""")
    @GetMapping
    public InfoResponse info() {
        return info;
    }
}
