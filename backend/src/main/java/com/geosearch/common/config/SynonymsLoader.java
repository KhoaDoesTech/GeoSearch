package com.geosearch.common.config;

import com.geosearch.common.util.Synonyms;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.apache.commons.logging.Log;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.boot.logging.DeferredLogFactory;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.PropertyResolver;

/** Reads the synonyms before anything else, because every place and every name is read with them. */
public class SynonymsLoader implements EnvironmentPostProcessor, Ordered {

    public static final String VARIABLE = "GEOSEARCH_SYNONYMS_FILE";
    private static final String PROPERTY = "geosearch.synonyms-file";
    /** Many servers are only the JAR file, so it may be missing there, and nowhere else. */
    private static final String DEFAULT = "config/synonyms.txt";

    private final Log log;

    public SynonymsLoader(DeferredLogFactory logs) {
        this.log = logs.getLog(SynonymsLoader.class);
    }

    /** After application.yml and .env. */
    @Override
    public int getOrder() {
        return ConfigDataEnvironmentPostProcessor.ORDER + 1;
    }

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        Synonyms.use(read(environment));
        log.info("Synonyms: " + describe(environment));
    }

    /** Where the synonyms of a server with these settings come from. */
    public static String describe(PropertyResolver settings) {
        Path file = file(settings);
        return file == null ? "the built-in ones, there is no " + Path.of(DEFAULT).toAbsolutePath() : file.toString();
    }

    /** Those that a server with these settings uses. */
    public static Synonyms read(PropertyResolver settings) {
        Path file = file(settings);
        try {
            if (file == null) {
                return Synonyms.builtIn();
            }
            return Synonyms.read(Files.readAllBytes(file));
        } catch (IOException e) {
            throw new InvalidSettingException(VARIABLE, "Cannot read " + file);
        } catch (IllegalStateException e) {
            throw new InvalidSettingException(VARIABLE, e.getMessage());
        } catch (IllegalArgumentException e) {
            throw new InvalidSettingException(VARIABLE, e.getMessage() + ". Correct the file " + file,
                    "Correct this file, the setting is right.");
        }
    }

    /** Null for the built-in ones. */
    private static Path file(PropertyResolver settings) {
        Path file = InvalidSettingException.path(VARIABLE, settings.getProperty(PROPERTY, DEFAULT));
        return file.equals(Path.of(DEFAULT).toAbsolutePath()) && Files.notExists(file) ? null : file;
    }
}
