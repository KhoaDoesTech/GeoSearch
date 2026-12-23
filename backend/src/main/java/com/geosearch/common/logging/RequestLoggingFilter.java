package com.geosearch.common.logging;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Gives every request an id and logs how it ended. The id is the one of the client, the trace id of a W3C traceparent
 * header, or a new one, so that the lines of one call can be found across services. The query string is not logged: what
 * people search for can be personal. The security headers of the responses are set by Spring Security.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestLoggingFilter extends OncePerRequestFilter {

    public static final String REQUEST_ID_HEADER = "X-Request-Id";

    private static final Logger log = LoggerFactory.getLogger(RequestLoggingFilter.class);
    /** The id of the request in the log context, also in structured logs. */
    public static final String MDC_KEY = "requestId";
    private static final String TRACE_KEY = "trace.id";
    private static final String TRACEPARENT = "traceparent";
    /** https://www.w3.org/TR/trace-context/ */
    private static final Pattern TRACE = Pattern.compile("[0-9a-f]{2}-([0-9a-f]{32})-[0-9a-f]{16}-[0-9a-f]{2}");
    /** An id of the client is only kept when it cannot break the log. */
    private static final Pattern SAFE_ID = Pattern.compile("[\\w.-]{1,64}");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String trace = traceId(request.getHeader(TRACEPARENT));
        String sent = request.getHeader(REQUEST_ID_HEADER);
        String id = sent != null && SAFE_ID.matcher(sent).matches()
                ? sent
                : trace != null ? trace : UUID.randomUUID().toString();
        if (trace != null) {
            MDC.put(TRACE_KEY, trace);
        }
        MDC.put(MDC_KEY, id);
        response.setHeader(REQUEST_ID_HEADER, id);
        long start = System.nanoTime();
        try {
            chain.doFilter(request, response);
        } finally {
            log.info("{} {} {} {}ms client={}", request.getMethod(), request.getRequestURI(), response.getStatus(),
                    (System.nanoTime() - start) / 1_000_000, request.getRemoteAddr());
            MDC.remove(MDC_KEY);
            MDC.remove(TRACE_KEY);
        }
    }

    private static String traceId(String traceparent) {
        if (traceparent == null) {
            return null;
        }
        Matcher matcher = TRACE.matcher(traceparent.strip());
        return matcher.matches() ? matcher.group(1) : null;
    }
}
