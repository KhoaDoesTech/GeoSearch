package com.geosearch.common.config;

import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.ApiVersionConfigurer;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** API versioning by the second part of the path, as in /api/v1/autocomplete, query parameters and page caching. */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    public static final String API = "/api/{version}";
    public static final String V1 = "1";

    private final boolean webEnabled;

    public WebConfig(@Value("${spring.web.resources.add-mappings}") boolean webEnabled) {
        this.webEnabled = webEnabled;
    }

    /** The built page. Its files are named by their content, so browsers can keep them. */
    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        if (!webEnabled) {
            return;
        }
        registry.addResourceHandler("/assets/**")
                .addResourceLocations("classpath:/static/assets/")
                .setCacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable());
    }

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(new ParameterRecordResolver());
    }

    /** Only the API has versions, not the health check or the documentation. */
    @Override
    public void configureApiVersioning(ApiVersionConfigurer configurer) {
        configurer.usePathSegment(1, path -> path.value().startsWith("/api/"))
                .addSupportedVersions(V1)
                .setVersionRequired(false);
    }
}
