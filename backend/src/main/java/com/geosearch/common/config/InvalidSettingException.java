package com.geosearch.common.config;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;

/** A setting that keeps the server from starting. {@link InvalidSettingAnalyzer} says so without a stack trace. */
public class InvalidSettingException extends IllegalArgumentException {

    private final String variable;
    private final String advice;

    /**
     * @param variable the name that is set in {@code .env}
     * @param reason why its value cannot be used, without a password
     */
    public InvalidSettingException(String variable, String reason) {
        this(variable, reason, "Correct " + variable + " in .env or in the environment.");
    }

    /** @param advice what to do, when the setting itself is right */
    public InvalidSettingException(String variable, String reason, String advice) {
        super(reason);
        this.variable = variable;
        this.advice = advice;
    }

    public String variable() {
        return variable;
    }

    public String advice() {
        return advice;
    }

    public static Path path(String variable, String value) {
        try {
            return Path.of(value).toAbsolutePath();
        } catch (InvalidPathException e) {
            throw new InvalidSettingException(variable, "This is no path of this system: " + value);
        }
    }
}
