package com.geosearch.common.config;

import com.geosearch.common.util.Encodings;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.boot.env.PropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.springframework.core.io.Resource;

/**
 * Reads a {@code .env} file as Docker Compose does, so that the same file works in every way to run. Read as
 * properties, quotes would become part of a key and the backslashes of a Windows path would be lost.
 */
public class EnvFileLoader implements PropertySourceLoader {

    private static final Pattern LINE = Pattern.compile("\\s*([A-Za-z_][A-Za-z0-9_]*)\\s*=\\s*(.*?)\\s*");
    private static final Pattern QUOTED = Pattern.compile("'([^']*)'(?:\\s+#.*)?|\"([^\"]*)\"(?:\\s+#.*)?");
    private static final Pattern COMMENT = Pattern.compile("(?:^|\\s+)#.*");
    private static final String BYTE_ORDER_MARK = "\uFEFF";

    @Override
    public String[] getFileExtensions() {
        return new String[] {"env"};
    }

    @Override
    public List<PropertySource<?>> load(String name, Resource resource) throws IOException {
        Map<String, Object> variables = new LinkedHashMap<>();
        byte[] content = resource.getContentAsByteArray();
        new String(content, Encodings.of(content)).replaceFirst("^" + BYTE_ORDER_MARK, "").lines()
                .map(LINE::matcher)
                .filter(Matcher::matches)
                .forEach(line -> variables.put(line.group(1), value(line.group(2))));
        // With this name the variables also set the properties of Spring, as real environment variables do.
        return List.of(new SystemEnvironmentPropertySource(
                name + "-" + StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
                EmptyVariables.removedFrom(variables)));
    }

    private static String value(String text) {
        Matcher quoted = QUOTED.matcher(text);
        if (quoted.matches()) {
            return quoted.group(1) != null ? quoted.group(1) : quoted.group(2);
        }
        return COMMENT.matcher(text).replaceFirst("");
    }
}
