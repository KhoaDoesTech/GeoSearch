package com.geosearch.common.security;

import com.geosearch.common.config.ApiProperties;
import com.geosearch.common.exception.ApiException;
import com.geosearch.common.exception.ErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Optional;
import java.util.Set;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * How often a client may call the API, or anything else with a key: the monitoring endpoints check it too. Changes of
 * the data have their own, lower limit. It runs before the key is checked, so that a wrong key counts as well and keys
 * cannot be guessed quickly. Preflight requests of browsers were already answered by the CORS filter.
 */
class RateLimitFilter extends OncePerRequestFilter {

    static final String LIMIT_HEADER = "X-RateLimit-Limit";
    static final String REMAINING_HEADER = "X-RateLimit-Remaining";
    private static final Set<String> CHANGES =
            Set.of(HttpMethod.POST.name(), HttpMethod.PUT.name(), HttpMethod.DELETE.name(), HttpMethod.PATCH.name());

    /** Matches the decoded path, so that the limit cannot be passed by encoding it. */
    private final RequestMatcher api = PathPatternRequestMatcher.withDefaults().matcher("/api/**");
    private final Optional<RateLimiter> requests;
    private final Optional<RateLimiter> changes;
    private final HandlerExceptionResolver errors;

    RateLimitFilter(ApiProperties properties, HandlerExceptionResolver errors) {
        this.requests = limiter(properties.requestsPerMinute());
        this.changes = limiter(properties.changesPerMinute());
        this.errors = errors;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return HttpMethod.OPTIONS.matches(request.getMethod())
                || (!api.matches(request) && ApiKeyFilter.sentKey(request) == null);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Optional<RateLimiter> limiter = CHANGES.contains(request.getMethod()) ? changes : requests;
        if (limiter.isPresent()) {
            RateLimiter.Decision decision = limiter.get().acquire(request.getRemoteAddr());
            response.setIntHeader(LIMIT_HEADER, limiter.get().perMinute());
            response.setIntHeader(REMAINING_HEADER, decision.remaining());
            if (!decision.allowed()) {
                long seconds = decision.retryAfterSeconds();
                response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(seconds));
                errors.resolveException(request, response, null, new ApiException(ErrorCode.RATE_LIMITED,
                        "Too many requests. Try again in " + seconds + (seconds == 1 ? " second." : " seconds.")));
                return;
            }
        }
        chain.doFilter(request, response);
    }

    private static Optional<RateLimiter> limiter(int perMinute) {
        return perMinute > 0 ? Optional.of(new RateLimiter(perMinute, System::nanoTime)) : Optional.empty();
    }
}
