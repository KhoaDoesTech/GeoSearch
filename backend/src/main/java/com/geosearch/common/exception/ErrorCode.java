package com.geosearch.common.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;

/**
 * The stable, machine-readable reason of an error, sent as the {@code code} member of every Problem Details response.
 * Clients choose their message by it, the {@code detail} text is for developers and can change.
 */
public enum ErrorCode {

    /** A query parameter is missing or has a wrong value. */
    INVALID_PARAMETER(HttpStatus.BAD_REQUEST),
    /** The request itself cannot be read: a broken body, a missing part, a URL that is not allowed. */
    INVALID_REQUEST(HttpStatus.BAD_REQUEST),
    /** The API version in the path is not supported. */
    UNSUPPORTED_API_VERSION(HttpStatus.BAD_REQUEST),
    /** A file that cannot be read: not .xlsx, CSV or JSON, broken, not UTF-8. */
    INVALID_FILE(HttpStatus.BAD_REQUEST),
    /** Data that was read but cannot be used: missing columns, no usable row, too many rows. */
    INVALID_DATA(HttpStatus.UNPROCESSABLE_CONTENT),
    /** More places than the memory of the server can index. */
    DATA_TOO_LARGE(HttpStatus.UNPROCESSABLE_CONTENT),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED),
    FORBIDDEN(HttpStatus.FORBIDDEN),
    NOT_FOUND(HttpStatus.NOT_FOUND),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED),
    NOT_ACCEPTABLE(HttpStatus.NOT_ACCEPTABLE),
    /** Places of an import file, or a database user without the permission: they are changed there. */
    DATASET_READ_ONLY(HttpStatus.CONFLICT),
    /** Replacing the places would delete rows of the database, which has to be confirmed. */
    DELETIONS_NOT_CONFIRMED(HttpStatus.CONFLICT),
    /** A sync was asked for, but no import folder or database is configured. */
    NO_DATA_SOURCE(HttpStatus.CONFLICT),
    /** The import files or database cannot be read or changed. */
    SOURCE_UNAVAILABLE(HttpStatus.BAD_GATEWAY),
    PAYLOAD_TOO_LARGE(HttpStatus.CONTENT_TOO_LARGE),
    UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE),
    RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR);

    private final HttpStatus status;

    ErrorCode(HttpStatus status) {
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }

    /** The code of an error that the framework raised, by its status. */
    public static ErrorCode of(HttpStatusCode status) {
        return switch (status.value()) {
            case 400 -> INVALID_REQUEST;
            case 401 -> UNAUTHORIZED;
            case 403 -> FORBIDDEN;
            case 404 -> NOT_FOUND;
            case 405 -> METHOD_NOT_ALLOWED;
            case 406 -> NOT_ACCEPTABLE;
            case 413 -> PAYLOAD_TOO_LARGE;
            case 415 -> UNSUPPORTED_MEDIA_TYPE;
            case 422 -> INVALID_DATA;
            case 429 -> RATE_LIMITED;
            default -> INTERNAL_ERROR;
        };
    }
}
