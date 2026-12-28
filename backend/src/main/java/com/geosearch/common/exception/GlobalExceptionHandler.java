package com.geosearch.common.exception;

import com.geosearch.common.logging.RequestLoggingFilter;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.FileSystemException;
import java.util.Set;
import org.apache.tomcat.util.http.InvalidParameterException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.TypeMismatchException;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.accept.InvalidApiVersionException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.springframework.web.util.DisconnectedClientHelper;

/**
 * Every error is a Problem Details object (RFC 9457) with two more members: {@code code}, one of {@link ErrorCode}, and
 * {@code request_id}, the id of the request in the log. The base class covers the errors of Spring MVC. Errors of the
 * security filters arrive here too, through the handler exception resolver. Anything else is a bug: it is logged and
 * the client learns nothing about it.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    /** Where a browser looks for the web page, as Spring names it. */
    private static final Set<String> PAGE = Set.of("", "/", "index.html", "/index.html");

    @ExceptionHandler
    ResponseEntity<Object> api(ApiException e, WebRequest request) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(e.code().status(), e.getMessage());
        body.setProperty("code", e.code().name());
        if (e.parameter() != null) {
            body.setProperty("parameter", e.parameter());
        }
        return handleExceptionInternal(e, body, new HttpHeaders(), e.code().status(), request);
    }

    /** Sent by the security filters, see {@code SecurityConfig}. */
    @ExceptionHandler
    ResponseEntity<Object> unauthorized(AuthenticationException e, WebRequest request) {
        return api(new ApiException(ErrorCode.UNAUTHORIZED, e.getMessage()), request);
    }

    @ExceptionHandler
    ResponseEntity<Object> forbidden(AccessDeniedException e, WebRequest request) {
        return api(new ApiException(ErrorCode.FORBIDDEN, e.getMessage()), request);
    }

    /** Bodies are read lazily, in the controller, so their errors come here and not to the base class. */
    @ExceptionHandler({MultipartException.class, IOException.class})
    ResponseEntity<Object> unreadableBody(Exception e, WebRequest request) {
        if (DisconnectedClientHelper.isClientDisconnectedException(e)) {
            return unexpected(e, request);
        }
        if (isOfTheDisk(NestedExceptionUtils.getMostSpecificCause(e))) {
            log.error("What a client sent cannot be kept on the disk", e);
            return api(new ApiException(ErrorCode.SOURCE_UNAVAILABLE, "The server cannot keep the data on its disk while "
                    + "it reads it, so nothing was changed. The disk may be full, see the server log", e), request);
        }
        return e instanceof MultipartException
                ? api(new ApiException(ErrorCode.INVALID_REQUEST, "The request is not valid multipart/form-data"),
                        request)
                : unexpected(e, request);
    }

    /** Tomcat has classes of its own for a connection that breaks and for a body that is wrong. */
    private static boolean isOfTheDisk(Throwable cause) {
        return cause.getClass() == IOException.class || cause instanceof FileSystemException
                || cause instanceof FileNotFoundException;
    }

    /** The query is read lazily too: Tomcat refuses a wrong encoding, such as "%ZZ", and more than 1000 parameters. */
    @ExceptionHandler
    ResponseEntity<Object> unreadableQuery(InvalidParameterException e, WebRequest request) {
        return api(new ApiException(ErrorCode.INVALID_REQUEST,
                "The query cannot be read: it is not correctly percent-encoded UTF-8, or has more than 1000 parameters"),
                request);
    }

    @Override
    protected ResponseEntity<Object> handleMissingServletRequestParameter(MissingServletRequestParameterException e,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return api(ApiException.invalidParameter(e.getParameterName(), e.getParameterName() + " is missing"), request);
    }

    @Override
    protected ResponseEntity<Object> handleTypeMismatch(
            TypeMismatchException e, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        if (!(e instanceof MethodArgumentTypeMismatchException argument)) {
            return super.handleTypeMismatch(e, headers, status, request);
        }
        String expected = argument.getRequiredType() == boolean.class ? "true or false" : "another value";
        return api(ApiException.invalidParameter(argument.getName(), argument.getName() + " must be " + expected),
                request);
    }

    @ExceptionHandler
    ResponseEntity<Object> unexpected(Exception e, WebRequest request) {
        // A client that went away before the answer was sent is not an error of the server.
        if (DisconnectedClientHelper.isClientDisconnectedException(e)) {
            log.debug("The client closed the connection");
            return null;
        }
        return api(new ApiException(ErrorCode.INTERNAL_ERROR,
                "Unexpected server error. Report the X-Request-Id of this response.", e), request);
    }

    /** A path that is no endpoint, which Spring would call a missing static resource. */
    @Override
    protected ResponseEntity<Object> handleNoResourceFoundException(
            NoResourceFoundException e, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return notFound(e, e.getResourcePath(), headers, status, request);
    }

    /** The same on a server without the web page, which has no static resources. */
    @Override
    protected ResponseEntity<Object> handleNoHandlerFoundException(
            NoHandlerFoundException e, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return notFound(e, e.getRequestURL(), headers, status, request);
    }

    private ResponseEntity<Object> notFound(
            Exception e, String path, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        String detail = PAGE.contains(path)
                ? "This server has no web page, only the API at /api/v1"
                : "There is no such resource";
        return handleExceptionInternal(
                e, ProblemDetail.forStatusAndDetail(status, detail), headers, status, request);
    }

    /**
     * Adds the code and the request id to every Problem Details body, also to those the base class creates. Every server
     * error is logged here with its stack trace, also one of Spring itself, such as a response that cannot be written.
     */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception e, Object body, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        // A source that cannot be read is no fault of the server, and is already logged where it is read.
        if (status.is5xxServerError()
                && !(e instanceof ApiException api && api.code() == ErrorCode.SOURCE_UNAVAILABLE)) {
            log.error("Unexpected error", e);
        }
        ResponseEntity<Object> response = super.handleExceptionInternal(e, body, headers, status, request);
        if (response != null && response.getBody() instanceof ProblemDetail problem) {
            if (problem.getProperties() == null || !problem.getProperties().containsKey("code")) {
                problem.setProperty("code", codeOf(e, status).name());
            }
            problem.setProperty("request_id", MDC.get(RequestLoggingFilter.MDC_KEY));
        }
        return response;
    }

    private static ErrorCode codeOf(Exception e, HttpStatusCode status) {
        return e instanceof InvalidApiVersionException ? ErrorCode.UNSUPPORTED_API_VERSION : ErrorCode.of(status);
    }
}
