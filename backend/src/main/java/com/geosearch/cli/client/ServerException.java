package com.geosearch.cli.client;

import com.geosearch.cli.support.CommandFailedException;

/** The server refused a request. */
public class ServerException extends CommandFailedException {

    private final int status;
    private final String body;

    /** @param body the answer of the server, null when it is not JSON */
    ServerException(String message, int status, String body) {
        super(message);
        this.status = status;
        this.body = body;
    }

    /** What the server would answer, known before the file is sent. */
    public static ServerException tooLarge(String size, String allowed) {
        return new ServerException("The file has " + size + ", the server takes " + allowed + System.lineSeparator()
                + GeoSearchClient.TOO_LARGE_ADVICE, GeoSearchClient.TOO_LARGE, null);
    }

    /** Whether it is about the data that was sent, so that other data can still be accepted. */
    public boolean isAboutTheData() {
        return status == 400 || status == 409 || status == 413 || status == 422;
    }

    public String body() {
        return body;
    }
}
