package com.geosearch.cli.config;

import java.util.HashMap;
import java.util.Map;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

/** The settings of application.yml with variables of a test, and never those of the developer. */
public final class TestSettings {

    private static final Map<String, Object> NOTHING_SET = Map.of("VIETMAP_API_KEY", "", "GEOSEARCH_ADMIN_KEY", "",
            "GEOSEARCH_IMPORT_PATH", "", "GEOSEARCH_DATA_DIR", "", "GEOSEARCH_DATABASE_URL", "",
            "GEOSEARCH_PORT", "0");

    private TestSettings() {
    }

    public static Settings of(Map<String, String> variables) {
        Map<String, Object> system = new HashMap<>(NOTHING_SET);
        system.putAll(variables);
        StandardEnvironment environment = new StandardEnvironment() {
            @Override
            public Map<String, Object> getSystemEnvironment() {
                return system;
            }
        };
        // Surefire adds the configuration of the server tests, which has other values.
        environment.getPropertySources().addFirst(new MapPropertySource("only the real configuration",
                Map.of("spring.config.location", "classpath:/application.yml")));
        return new Settings(environment);
    }
}
