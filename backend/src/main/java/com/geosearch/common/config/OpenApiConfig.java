package com.geosearch.common.config;

import com.geosearch.common.exception.ErrorCode;
import io.swagger.v3.core.jackson.ModelResolver;
import io.swagger.v3.core.util.Json31;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Paths;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.JsonSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.boot.info.BuildProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.PropertyNamingStrategies;

/**
 * The description of the API at /openapi, shown at /scalar. Errors are described once, here, and added to every
 * operation.
 */
@Configuration
public class OpenApiConfig {

    /** The name of the security scheme that operations changing data refer to. */
    public static final String ADMIN_KEY = "adminKey";
    private static final String PROBLEM = "Problem";
    private static final String DESCRIPTION = """
            Hybrid autocomplete: searches your places (the dataset, held in memory) and VietMap at the same time, and \
            merges both into one ranked list in the format of VietMap Autocomplete v4.

            - **Search:** `GET /api/v1/autocomplete` for applications, `GET /api/v1/search` to see scores and tune.
            - **Data:** `/api/v1/dataset` to add, update and delete places, from JSON, Excel or CSV. A server with an \
            admin key asks for it in the header `X-API-Key` on these changes.
            - **Errors:** Problem Details (RFC 9457) with a stable `code`; `request_id` finds the request in the logs.
            - **Limits:** requests are limited per client address, see `X-RateLimit-Remaining` and `Retry-After`.""";

    @Bean
    OpenAPI geoSearchApi(Optional<BuildProperties> build) {
        return new OpenAPI()
                .info(new Info()
                        .title("GeoSearch API")
                        .version(build.map(BuildProperties::getVersion).orElse("dev"))
                        .description(DESCRIPTION)
                        .license(new License().name("Apache 2.0").identifier("Apache-2.0")))
                // Where the description itself is. Otherwise springdoc writes the address of each request, which is
                // wrong behind a proxy, and in the openapi.json of a release.
                .servers(List.of(new Server().url("/").description("This server")))
                .components(new Components()
                        .addSecuritySchemes(ADMIN_KEY, new SecurityScheme()
                                .type(SecurityScheme.Type.APIKEY)
                                .in(SecurityScheme.In.HEADER)
                                .name("X-API-Key")
                                .description("Only needed when the server has an admin key (GEOSEARCH_ADMIN_KEY). "
                                        + "Also accepted as Authorization: Bearer."))
                        .addSchemas(PROBLEM, problemSchema())
                        .addResponses(PROBLEM, new ApiResponse()
                                .description("Another error, see `code`")
                                .content(problem())));
    }

    /**
     * The schemas with the field names of the responses. The reader of the models does not see
     * spring.jackson.property-naming-strategy.
     */
    @Bean
    ModelResolver snakeCaseSchemas() {
        ObjectMapper mapper = Json31.mapper().rebuild()
                .propertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE)
                .build();
        return new ModelResolver(mapper).openapi31(true);
    }

    /** springdoc writes the version into the paths without the "v" of the URL. */
    @Bean
    OpenApiCustomizer versionedPaths() {
        return api -> {
            Paths paths = new Paths();
            api.getPaths().forEach((path, item) ->
                    paths.addPathItem(path.replaceFirst("^/api/(?=\\d)", "/api/v"), item));
            api.setPaths(paths);
        };
    }

    /** Every operation says which errors it can answer with, by what it takes and does. */
    @Bean
    OpenApiCustomizer errorResponses() {
        return api -> api.getPaths().forEach((path, item) -> item.readOperations().forEach(operation -> {
            ApiResponses responses = operation.getResponses();
            if (operation.getParameters() != null || operation.getRequestBody() != null) {
                add(responses, HttpStatus.BAD_REQUEST, "A parameter or the data is missing or wrong");
            }
            if (operation.getSecurity() != null) {
                add(responses, HttpStatus.UNAUTHORIZED, "The admin key is missing or wrong");
                add(responses, HttpStatus.FORBIDDEN, "A web page of another site that is not allowed");
                add(responses, HttpStatus.CONFLICT, "Not possible with this source of the data, see `code`");
                add(responses, HttpStatus.BAD_GATEWAY, "The import files, the database or the disk cannot be used");
            }
            if (path.contains("{id}")) {
                add(responses, HttpStatus.NOT_FOUND, "There is no place with this id");
            }
            if (operation.getRequestBody() != null) {
                add(responses, HttpStatus.CONTENT_TOO_LARGE, "More than `max_file_size` of the status");
                add(responses, HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Neither JSON nor multipart/form-data");
                add(responses, HttpStatus.UNPROCESSABLE_CONTENT, "Nothing in the data can be used, or it is too much");
            }
            add(responses, HttpStatus.TOO_MANY_REQUESTS, "Too many requests. Try again after `Retry-After` seconds")
                    .addHeaderObject(HttpHeaders.RETRY_AFTER,
                            new Header().description("Seconds to wait").schema(new IntegerSchema()));
            responses.setDefault(new ApiResponse().$ref("#/components/responses/" + PROBLEM));
        }));
    }

    private static ApiResponse add(ApiResponses responses, HttpStatus status, String description) {
        ApiResponse response = new ApiResponse().description(description).content(problem());
        responses.addApiResponse(String.valueOf(status.value()), response);
        return response;
    }

    private static Content problem() {
        return new Content().addMediaType("application/problem+json",
                new MediaType().schema(new Schema<>().$ref("#/components/schemas/" + PROBLEM)));
    }

    /** Responses always have all of their fields, so generated clients need no check whether one is there. */
    @Bean
    OpenApiCustomizer completeResponses() {
        return api -> api.getComponents().getSchemas().forEach((name, schema) -> {
            Map<String, Schema<?>> fields = properties(schema);
            if (!name.equals(PROBLEM)) {
                schema.setRequired(List.copyOf(fields.keySet()));
            }
            fields.replaceAll((field, type) -> type.get$ref() != null && type.getTypes() != null
                    ? nullable(type) : type);
        });
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Schema<?>> properties(Schema<?> schema) {
        return (Map<String, Schema<?>>) (Map<String, ?>) schema.getProperties();
    }

    /** The reader of the models writes "null and this reference", which no value fulfils. */
    private static Schema<?> nullable(Schema<?> reference) {
        return new JsonSchema().description(reference.getDescription()).anyOf(List.of(
                new Schema<>().$ref(reference.get$ref()), new JsonSchema().types(Set.of("null"))));
    }

    private static Schema<?> problemSchema() {
        StringSchema code = new StringSchema();
        code.setEnum(Arrays.stream(ErrorCode.values()).map(Enum::name).toList());
        return new ObjectSchema()
                .required(List.of("title", "status", "detail", "code", "request_id"))
                .addProperty("title", new StringSchema())
                .addProperty("status", new IntegerSchema())
                .addProperty("detail", new StringSchema())
                .addProperty("code", code)
                .addProperty("request_id", new StringSchema())
                .addProperty("parameter", new StringSchema().description("The wrong query parameter, if any."));
    }
}
