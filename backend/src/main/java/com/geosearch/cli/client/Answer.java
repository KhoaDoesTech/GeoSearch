package com.geosearch.cli.client;

/**
 * An answer of the server.
 *
 * @param json exactly as it was sent, for programs
 */
public record Answer<T>(String json, T value) {
}
