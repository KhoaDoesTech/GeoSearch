package com.geosearch.common.controller;

import com.geosearch.common.exception.ErrorCode;
import com.geosearch.common.exception.GlobalExceptionHandler;
import com.geosearch.common.logging.RequestLoggingFilter;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Answers what never reaches a controller, such as a URL that the firewall of Spring Security refuses, in the same form
 * as {@link GlobalExceptionHandler}. Without it Spring Boot answers with an object or a page of its own.
 */
@Hidden
@RestController
class ErrorPageController implements ErrorController {

    @RequestMapping("${spring.web.error.path:/error}")
    ResponseEntity<ProblemDetail> error(HttpServletRequest request, HttpServletResponse response) {
        // Without a status somebody has opened this address itself.
        HttpStatusCode status = request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE) instanceof Integer code
                ? HttpStatusCode.valueOf(code)
                : HttpStatus.NOT_FOUND;
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, switch (status.value()) {
            case 400 -> "The request is not allowed. A path cannot have //, \\, ; or % in it, also not encoded";
            case 404 -> "There is no such resource";
            case 405 -> "This method is not supported";
            case 408 -> "The request did not arrive completely, the connection was too slow or broke. Send it again";
            default -> "The request cannot be answered";
        });
        problem.setProperty("code", ErrorCode.of(status).name());
        problem.setProperty("request_id", response.getHeader(RequestLoggingFilter.REQUEST_ID_HEADER));
        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_PROBLEM_JSON).body(problem);
    }
}
