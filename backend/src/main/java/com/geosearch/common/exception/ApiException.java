package com.geosearch.common.exception;

/**
 * An error the client can do something about. {@link GlobalExceptionHandler} turns it into a Problem Details response
 * with the status and code of {@link ErrorCode}.
 */
public class ApiException extends RuntimeException {

    private final ErrorCode code;
    /** The query parameter that is wrong, null when it is not about one. */
    private final String parameter;

    public ApiException(ErrorCode code, String detail) {
        this(code, detail, null, null);
    }

    public ApiException(ErrorCode code, String detail, Throwable cause) {
        this(code, detail, null, cause);
    }

    private ApiException(ErrorCode code, String detail, String parameter, Throwable cause) {
        super(detail, cause);
        this.code = code;
        this.parameter = parameter;
    }

    /** A query parameter with a wrong value. */
    public static ApiException invalidParameter(String parameter, String detail) {
        return new ApiException(ErrorCode.INVALID_PARAMETER, detail, parameter, null);
    }

    public ErrorCode code() {
        return code;
    }

    public String parameter() {
        return parameter;
    }
}
