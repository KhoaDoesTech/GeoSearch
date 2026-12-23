package com.geosearch.common.config;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;

/** A setting that keeps the server from starting. {@link InvalidSettingAnalyzer} says so without a stack trace. */
public class InvalidSettingException extends IllegalArgumentException {

    private final String variable;

    /**
     * @param variable the name that is set in {@code .env}
     * @param reason why its value cannot be used, without a password
     */
    public InvalidSettingException(String variable, String reason) {
        super(reason);
        this.variable = variable;
    }

    public String variable() {
        return variable;
    }

    /** The absolute path in a setting. */
    public static Path path(String variable, String value) {
        try {
            return Path.of(value).toAbsolutePath();
        } catch (InvalidPathException e) {
            throw new InvalidSettingException(variable, "This is no path of this system: " + value);
        }
    }
}
