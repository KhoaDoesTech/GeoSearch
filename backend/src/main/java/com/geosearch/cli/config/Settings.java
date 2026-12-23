package com.geosearch.cli.config;

import com.geosearch.cli.support.CommandFailedException;
import com.geosearch.cli.support.Program;
import com.geosearch.common.config.ApiProperties;
import com.geosearch.common.config.EmptyVariables;
import com.geosearch.common.io.TableReader;
import com.geosearch.dataset.config.DatasetProperties;
import com.geosearch.dataset.config.UploadLimit;
import com.geosearch.dataset.importer.PlaceImporter;
import com.geosearch.geography.service.AdminDirectory;
import com.geosearch.search.config.SearchProperties;
import com.geosearch.vietmap.config.VietmapProperties;
import jakarta.validation.Validation;
import java.net.InetAddress;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.AbstractBindHandler;
import org.springframework.boot.context.properties.bind.BindContext;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.bind.validation.BindValidationException;
import org.springframework.boot.context.properties.bind.validation.ValidationBindHandler;
import org.springframework.boot.context.properties.source.ConfigurationPropertyName;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.boot.servlet.autoconfigure.MultipartProperties;
import org.springframework.boot.web.server.autoconfigure.ServerProperties;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.springframework.util.ClassUtils;
import org.springframework.util.unit.DataSize;
import org.springframework.validation.FieldError;
import org.springframework.validation.beanvalidation.SpringValidatorAdapter;

/**
 * The settings of the server, read as the server reads them: application.yml, {@code .env}, variables and secrets,
 * bound to the same classes. So the commands cannot see other settings than the server does.
 */
public final class Settings {

    /** The scripts pass on what they know in variables with this start. They are no settings. */
    public static final String OF_THE_SCRIPTS = "GEOSEARCH_CLI_";

    /** Only read by Docker Compose, for the published image. */
    private static final Set<String> OF_DOCKER_COMPOSE = Set.of("GEOSEARCH_VERSION");
    /** ${NAME:default} */
    private static final Pattern PLACEHOLDER = Pattern.compile("\\$\\{([A-Z][A-Z0-9_]*):");
    private static final Pattern NAME = Pattern.compile("(?:GEOSEARCH|VIETMAP)_.*");
    private static final Map<Class<?>, String> EXPECTED = Map.of(
            Integer.class, "a whole number",
            Double.class, "a number, with a dot as in 0.5",
            Boolean.class, "true or false",
            Duration.class, "a time such as 3s or 500ms",
            DataSize.class, "a size such as 50MB",
            InetAddress.class, "an IP address of this machine");

    private final ConfigurableEnvironment environment;
    /** The properties of application.yml, which also has those that no variable is meant for. */
    private final Set<String> properties = new TreeSet<>();
    /** The variables that set some of them, by the property. */
    private final Map<String, String> variables = new LinkedHashMap<>();
    /** Null until it is needed, because it takes a moment to make. */
    private SpringValidatorAdapter validator;

    /** @param variables whose value is wrong */
    public record Problem(String variables, String reason) {
    }

    /** What a record of settings was bound to: a value, or the problems that keep the server from starting. */
    private record Bound<T>(T value, List<Problem> problems) {
    }

    Settings(ConfigurableEnvironment environment) {
        this.environment = environment;
        // As SpringApplication does it, in this order.
        new EmptyVariables().postProcessEnvironment(environment, null);
        try {
            ConfigDataEnvironmentPostProcessor.applyTo(environment);
        } catch (RuntimeException e) {
            // Not its message, which could show a value.
            throw new CommandFailedException("The settings cannot be read. Is .env a text file in UTF-8?");
        }
        ConfigurationPropertySources.attach(environment);
        for (PropertySource<?> source : environment.getPropertySources()) {
            if (source instanceof EnumerablePropertySource<?> file && source.getName().contains("application")) {
                for (String property : file.getPropertyNames()) {
                    properties.add(property);
                    Matcher placeholder = PLACEHOLDER.matcher(String.valueOf(file.getProperty(property)));
                    if (placeholder.lookingAt()) {
                        variables.putIfAbsent(property, placeholder.group(1));
                    }
                }
            }
        }
    }

    /** Those of a server that is started in the current folder. */
    public static Settings load() {
        return new Settings(new StandardEnvironment());
    }

    /** Where a server with these settings answers on this machine. */
    public String localUrl() {
        String host = environment.getProperty("server.address", "");
        boolean everywhere = host.isBlank() || host.equals("0.0.0.0") || host.equals("::");
        return "http://" + (everywhere ? "localhost" : host.contains(":") ? "[" + host + "]" : host) + ":"
                + environment.getProperty("server.port");
    }

    /** Blank without one. */
    public String adminKey() {
        // Bound like the server does it, because a key can have the characters of a placeholder.
        return Binder.get(environment).bind("geosearch.api.admin-key", String.class).orElse("").strip();
    }

    public Optional<ApiProperties> api() {
        return value(ApiProperties.class);
    }

    public Optional<DatasetProperties> dataset() {
        return value(DatasetProperties.class);
    }

    public Optional<VietmapProperties> vietmap() {
        return value(VietmapProperties.class);
    }

    public Optional<ServerProperties> server() {
        return value(ServerProperties.class);
    }

    public Optional<DataSize> maxUploadSize() {
        return value(MultipartProperties.class).map(MultipartProperties::getMaxFileSize);
    }

    /** The importer of the server, with its limits. */
    public PlaceImporter importer() {
        DatasetProperties properties = dataset()
                .orElseThrow(() -> new CommandFailedException("A setting is wrong, see: " + Program.call("check")));
        return new PlaceImporter(new AdminDirectory(),
                new TableReader.Limits(properties.maxRows(), properties.maxColumns()));
    }

    /** Every value that the server cannot use. */
    public List<Problem> problems() {
        List<Problem> problems = new ArrayList<>();
        for (Class<?> type : List.of(ServerProperties.class, MultipartProperties.class, ApiProperties.class,
                DatasetProperties.class, SearchProperties.class, VietmapProperties.class)) {
            problems.addAll(bind(prefix(type), type).problems());
        }
        for (String property : List.of("spring.web.resources.add-mappings", "springdoc.api-docs.enabled")) {
            problems.addAll(bind(property, Boolean.class).problems());
        }
        // The rule of DatasetController, which only the running server can apply.
        maxUploadSize().filter(size -> !UploadLimit.allows(size))
                .ifPresent(size -> problems.add(new Problem(UploadLimit.VARIABLE, UploadLimit.RULE)));
        // One variable can set several properties.
        return problems.stream().distinct().toList();
    }

    /** The names of the variables in the files .env that were read. Empty without one. */
    public Set<String> namesInEnvFile() {
        return environment.getPropertySources().stream()
                .filter(SystemEnvironmentPropertySource.class::isInstance)
                .filter(source -> !isSystem(source))
                .flatMap(source -> Arrays.stream(((SystemEnvironmentPropertySource) source).getPropertyNames()))
                .collect(Collectors.toCollection(TreeSet::new));
    }

    /** Names in .env that also are variables of the system with another value, which wins. */
    public Set<String> overridden() {
        Set<String> names = new TreeSet<>();
        PropertySource<?> system =
                environment.getPropertySources().get(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        for (PropertySource<?> source : environment.getPropertySources()) {
            if (source instanceof SystemEnvironmentPropertySource file && !isSystem(source)) {
                Arrays.stream(file.getPropertyNames())
                        .filter(system::containsProperty)
                        .filter(name -> !system.getProperty(name).equals(file.getProperty(name)))
                        .forEach(names::add);
            }
        }
        return names;
    }

    /** Names that look like settings of GeoSearch, but nothing reads them. */
    public Set<String> unknownNames() {
        Set<String> names = new TreeSet<>(namesInEnvFile());
        names.addAll(environment.getSystemEnvironment().keySet());
        names.removeIf(name -> !NAME.matcher(name).matches() || name.startsWith(OF_THE_SCRIPTS));
        names.removeAll(knownNames());
        // Spring also takes the name of a property, written as a variable.
        properties.forEach(property -> names.remove(asVariable(property)));
        return names;
    }

    public Set<String> knownNames() {
        Set<String> names = new TreeSet<>(variables.values());
        names.addAll(OF_DOCKER_COMPOSE);
        return names;
    }

    private static boolean isSystem(PropertySource<?> source) {
        return source.getName().equals(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
    }

    private <T> Optional<T> value(Class<T> type) {
        return Optional.ofNullable(bind(prefix(type), type).value());
    }

    private static String prefix(Class<?> type) {
        return AnnotationUtils.getAnnotation(type, ConfigurationProperties.class).prefix();
    }

    private <T> Bound<T> bind(String prefix, Class<T> type) {
        List<Problem> wrongValues = new ArrayList<>();
        AbstractBindHandler collector = new AbstractBindHandler() {
            /** Goes on after a value of the wrong type, so that all of them are found at once. */
            @Override
            public Object onFailure(ConfigurationPropertyName name, Bindable<?> target, BindContext context,
                    Exception error) throws Exception {
                if (!environment.containsProperty(name.toString())) {
                    throw error;
                }
                wrongValues.add(new Problem(variable(name), "must be " + expected(target.getType().resolve())));
                return null;
            }
        };
        try {
            T value = Binder.get(environment).bindOrCreate(prefix, Bindable.of(type),
                    new ValidationBindHandler(collector, validator()));
            return new Bound<>(wrongValues.isEmpty() ? value : null, wrongValues);
        } catch (BindException e) {
            return new Bound<>(null, wrongValues.isEmpty() ? problems(e) : wrongValues);
        }
    }

    private SpringValidatorAdapter validator() {
        if (validator == null) {
            validator = new SpringValidatorAdapter(Validation.buildDefaultValidatorFactory().getValidator());
        }
        return validator;
    }

    /** Each value was read, but the class of the settings refuses them. */
    private List<Problem> problems(BindException error) {
        Throwable cause = NestedExceptionUtils.getMostSpecificCause(error);
        if (cause instanceof BindValidationException invalid) {
            return invalid.getValidationErrors().getAllErrors().stream()
                    .map(field -> new Problem(field instanceof FieldError wrong
                            ? variable(error.getName().append(dashed(wrong.getField())))
                            : error.getName().toString(), field.getDefaultMessage()))
                    .toList();
        }
        String prefix = error.getName() + ".";
        String set = variables.entrySet().stream()
                .filter(entry -> entry.getKey().startsWith(prefix) && environment.containsProperty(entry.getValue()))
                .map(Map.Entry::getValue)
                .collect(Collectors.joining(", "));
        return List.of(new Problem(set, cause.getMessage()));
    }

    private String variable(ConfigurationPropertyName property) {
        return variables.getOrDefault(property.toString(), asVariable(property.toString()));
    }

    private static String asVariable(String property) {
        return property.toUpperCase(Locale.ROOT).replace('.', '_').replace("-", "");
    }

    private static String dashed(String field) {
        return field.replaceAll("([A-Z])", "-$1").toLowerCase(Locale.ROOT);
    }

    private static String expected(Class<?> type) {
        if (type.isEnum()) {
            return Arrays.stream(type.getEnumConstants()).map(Object::toString).map(String::toLowerCase)
                    .collect(Collectors.joining(" or "));
        }
        return EXPECTED.getOrDefault(ClassUtils.resolvePrimitiveIfNecessary(type),
                "another value");
    }
}
