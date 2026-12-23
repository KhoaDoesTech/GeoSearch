package com.geosearch.common.config;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;

/**
 * An empty environment variable counts as not set. Otherwise a leftover {@code GEOSEARCH_ADMIN_KEY=} would hide the key
 * of a Docker secret and leave the server open.
 */
public class EmptyVariables implements EnvironmentPostProcessor, Ordered {

    /** Empty turns these off, where not set means their default. */
    private static final Set<String> MAY_BE_EMPTY =
            Set.of("GEOSEARCH_IMPORT_PATH", "GEOSEARCH_DATA_DIR", "LOGGING_FILE_NAME");

    /** Before .env and the secrets are read, which come after the environment. */
    @Override
    public int getOrder() {
        return ConfigDataEnvironmentPostProcessor.ORDER - 1;
    }

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        MutablePropertySources sources = environment.getPropertySources();
        String name = StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME;
        PropertySource<?> system = sources.get(name);
        if (system instanceof SystemEnvironmentPropertySource variables) {
            sources.replace(name, new SystemEnvironmentPropertySource(name, removedFrom(variables.getSource())));
        }
    }

    static Map<String, Object> removedFrom(Map<String, Object> variables) {
        Map<String, Object> set = new LinkedHashMap<>(variables);
        set.entrySet().removeIf(variable -> variable.getValue().toString().isBlank()
                && !MAY_BE_EMPTY.contains(variable.getKey()));
        return set;
    }
}
