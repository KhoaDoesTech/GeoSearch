package com.geosearch.common.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

/** Behind a proxy that names the client in a header, every client has its own limit and the key is still needed. */
@SpringBootTest(properties = {"geosearch.api.changes-per-minute=1", "server.forward-headers-strategy=framework"})
@AutoConfigureMockMvc
class BehindProxyTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void theLimitCountsPerClientThatTheProxyNames() throws Exception {
        mvc.perform(delete("/api/v1/dataset/places/a").header("X-Forwarded-For", "203.0.113.1"))
                .andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/v1/dataset/places/a").header("X-Forwarded-For", "203.0.113.2"))
                .andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/v1/dataset/places/a").header("X-Forwarded-For", "203.0.113.1"))
                .andExpect(status().isTooManyRequests());
    }
}
