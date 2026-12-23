package com.geosearch.common.security;

import com.geosearch.common.config.ApiProperties;
import com.geosearch.common.logging.RequestLoggingFilter;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.authorization.AuthorityAuthorizationManager;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.CorsUtils;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Who may do what. Searching, reading and the health check are open. Changing data, which every method but GET, HEAD
 * and OPTIONS does, and the other actuator endpoints need the admin key when one is configured, so a new endpoint that
 * changes something is protected without any further rule.
 *
 * <p>Without a key, so that nothing has to be set up, whoever reaches the server may change data, except web pages of
 * other sites. With a key that rule is not needed: a page cannot send the key header without a preflight, which is
 * refused. There are no sessions or cookies, so no other CSRF protection is needed.
 */
@Configuration
public class SecurityConfig {

    private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);

    @Bean
    SecurityFilterChain apiSecurity(HttpSecurity http, ApiProperties properties, CorsConfigurationSource cors,
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver errors) throws Exception {
        boolean open = !properties.adminKeyRequired();
        if (open) {
            log.warn("GEOSEARCH_ADMIN_KEY is not set: everyone who can reach this server can change its data. Set it "
                    + "when other machines can reach the server");
        }
        AuthorizationManager<RequestAuthorizationContext> admin = open
                ? notFromAnotherSite(properties.allowedOrigins())
                : AuthorityAuthorizationManager.hasRole(ApiKeyFilter.ADMIN_ROLE);

        http.csrf(AbstractHttpConfigurer::disable)
                .cors(configurer -> configurer.configurationSource(cors))
                .sessionManagement(sessions -> sessions.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(requests -> requests
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                        .requestMatchers("/actuator/**").access(admin)
                        .requestMatchers(HttpMethod.GET).permitAll()
                        .requestMatchers(HttpMethod.HEAD).permitAll()
                        .requestMatchers(HttpMethod.OPTIONS).permitAll()
                        .anyRequest().access(admin))
                // The errors of the filters are answered like those of the controllers.
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint((request, response, e) -> {
                            if (open) {
                                errors.resolveException(request, response, null, new AccessDeniedException(
                                        "Web pages of other sites cannot change data. Add the site to "
                                                + "GEOSEARCH_ALLOWED_ORIGINS, or set GEOSEARCH_ADMIN_KEY"));
                                return;
                            }
                            response.setHeader(HttpHeaders.WWW_AUTHENTICATE,
                                    "ApiKey header=\"" + ApiKeyFilter.HEADER + "\"");
                            errors.resolveException(request, response, null, new InsufficientAuthenticationException(
                                    "A valid " + ApiKeyFilter.HEADER + " header with the admin key is required"));
                        })
                        .accessDeniedHandler((request, response, e) ->
                                errors.resolveException(request, response, null, e)));
        // The limit counts before the key is checked, so that keys cannot be guessed quickly.
        RateLimitFilter rateLimit = new RateLimitFilter(properties, errors);
        if (open) {
            http.addFilterBefore(rateLimit, AuthorizationFilter.class);
        } else {
            http.addFilterBefore(new ApiKeyFilter(properties.adminKey()), AuthorizationFilter.class)
                    .addFilterBefore(rateLimit, ApiKeyFilter.class);
        }
        return http.build();
    }

    /**
     * Browsers send Origin when a page calls another site, programs send neither header. Sec-Fetch-Site also says
     * same-origin behind a proxy that changes the host, where Origin and the host differ.
     */
    static AuthorizationManager<RequestAuthorizationContext> notFromAnotherSite(List<String> allowed) {
        CorsConfiguration sites = new CorsConfiguration();
        sites.setAllowedOrigins(allowed);
        return (authentication, context) -> {
            HttpServletRequest request = context.getRequest();
            String origin = request.getHeader(HttpHeaders.ORIGIN);
            String fetchSite = request.getHeader("Sec-Fetch-Site");
            return new AuthorizationDecision(origin == null || sites.checkOrigin(origin) != null
                    || (fetchSite == null ? !CorsUtils.isCorsRequest(request)
                            : fetchSite.equals("same-origin") || fetchSite.equals("none")));
        };
    }

    /** Without any configured origin only pages served from the same origin can read the responses. */
    @Bean
    CorsConfigurationSource corsConfigurationSource(ApiProperties properties) {
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        List<String> origins = properties.allowedOrigins();
        if (!origins.isEmpty()) {
            CorsConfiguration cors = new CorsConfiguration();
            cors.setAllowedOrigins(origins);
            cors.setAllowedMethods(List.of("GET", "HEAD", "POST", "PUT", "DELETE"));
            cors.setAllowedHeaders(List.of(HttpHeaders.CONTENT_TYPE, HttpHeaders.AUTHORIZATION, ApiKeyFilter.HEADER,
                    RequestLoggingFilter.REQUEST_ID_HEADER));
            cors.setExposedHeaders(List.of(RequestLoggingFilter.REQUEST_ID_HEADER, HttpHeaders.RETRY_AFTER,
                    RateLimitFilter.LIMIT_HEADER, RateLimitFilter.REMAINING_HEADER));
            cors.setMaxAge(3_600L);
            source.registerCorsConfiguration("/api/**", cors);
        }
        return source;
    }

    /** There are no user accounts. Without this bean Spring Boot would create one with a random password. */
    @Bean
    UserDetailsService noUsers() {
        return name -> {
            throw new UsernameNotFoundException("There are no user accounts");
        };
    }
}
