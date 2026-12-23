package com.geosearch.cli.support;

/** A command could not do its work. The message is for the user and says what to do. */
public class CommandFailedException extends RuntimeException {

    public CommandFailedException(String message) {
        super(message);
    }
}
