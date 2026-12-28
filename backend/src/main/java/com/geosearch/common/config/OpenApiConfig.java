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
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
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
    private static final String REQUEST_ID = "d60c46c5-fd77-4630-9c80-77afcf497bb6";
    /** What the operations answer without a parameter, or with a wrong one. The others need a text. */
    private static final Map<String, String> WRONG_PARAMETERS = Map.of(
            "findPlace", "id is missing",
            "deletePlaces", "id must be given 1 to 1000 times",
            "deleteAllPlaces", "confirm must be true or false");
    private static final Set<String> ABOVE_ZERO = Set.of("text_weight", "half_distance_km");
    private static final List<String> TAGS = List.of("Search", "Dataset", "Info");
    private static final String DESCRIPTION = """
            Hybrid autocomplete: searches your places (the dataset, held in memory) and VietMap at the same time, and \
            merges both into one ranked list in the format of VietMap Autocomplete v4. A place that is found in both \
            is listed once. Without places of your own, the list is the answer of VietMap.

            ## In three steps

            1. **Search** with `GET /api/v1/autocomplete` while the user types, and show `display` of each result.
            2. **Save** `source` and `ref_id` of what the user chose.
            3. **Read more** by the `ref_id`. For `dataset`, `GET /api/v1/dataset/places/{id}` returns every column of \
            your data, such as a phone number. For `vietmap`, the Place API v4 of VietMap returns the position.

            ## Good to know

            - **Keys:** searching and reading need none. A server with an admin key asks for it in the header \
            `X-API-Key` when data is changed. The VietMap key stays on the server.
            - **Short forms:** `q5`, `tphcm` or `bv` find your places by the file `synonyms.txt` of the server, which \
            you can extend with your own.
            - **Ranking:** `GET /api/v1/search` returns the same list with the score of each result.
            - **Errors:** Problem Details (RFC 9457). Decide by `code`, which is stable, not by `detail`. `request_id` \
            finds the request in the logs.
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

    /** springdoc sorts neither paths nor tags, and writes the version without the "v" of the URL. */
    @Bean
    OpenApiCustomizer sortedPathsWithVersion() {
        return api -> {
            Paths paths = new Paths();
            new TreeMap<>(api.getPaths()).forEach((path, item) ->
                    paths.addPathItem(path.replaceFirst("^/api/(?=\\d)", "/api/v"), item));
            api.setPaths(paths);
            api.getTags().sort(Comparator.comparing(tag -> TAGS.indexOf(tag.getName())));
        };
    }

    /** The annotation of a parameter cannot say "above 0", because 0 means there that nothing is set. */
    @Bean
    OpenApiCustomizer parametersAboveZero() {
        return api -> api.getPaths().values().stream().flatMap(item -> item.readOperations().stream())
                .filter(operation -> operation.getParameters() != null)
                .flatMap(operation -> operation.getParameters().stream())
                .filter(parameter -> ABOVE_ZERO.contains(parameter.getName()))
                .forEach(parameter -> parameter.getSchema().setExclusiveMinimumValue(BigDecimal.ZERO));
    }

    /** An answer without a description of its own has that of its schema. */
    @Bean
    OpenApiCustomizer describedResponses() {
        return api -> api.getPaths().values().stream().flatMap(item -> item.readOperations().stream())
                .map(operation -> operation.getResponses().get("200"))
                .filter(response -> response != null && response.getDescription().equals("OK"))
                .forEach(response -> {
                    String schema = response.getContent().values().iterator().next().getSchema().get$ref();
                    response.setDescription(api.getComponents().getSchemas()
                            .get(schema.substring(schema.lastIndexOf('/') + 1)).getDescription());
                });
    }

    /** Every operation says which errors it can answer with, by what it takes and does. */
    @Bean
    OpenApiCustomizer errorResponses() {
        return api -> api.getPaths().forEach((path, item) -> item.readOperations().forEach(operation -> {
            ApiResponses responses = operation.getResponses();
            if (operation.getRequestBody() != null) {
                add(responses, "A parameter or the data is missing or wrong", ErrorCode.INVALID_FILE,
                        "The file is not a .xlsx, .csv or .json file");
            } else if (operation.getParameters() != null && !path.contains("{id}")) {
                add(responses, "A parameter is missing or wrong", ErrorCode.INVALID_PARAMETER,
                        WRONG_PARAMETERS.getOrDefault(operation.getOperationId(), "Required parameter 'text' is not present."));
            }
            if (operation.getSecurity() != null) {
                add(responses, "The admin key is missing or wrong", ErrorCode.UNAUTHORIZED,
                        "A valid X-API-Key header with the admin key is required");
                add(responses, "A web page of another site that is not allowed", ErrorCode.FORBIDDEN,
                        "Web pages of other sites cannot change data. Add the site to GEOSEARCH_ALLOWED_ORIGINS, or "
                                + "set GEOSEARCH_ADMIN_KEY");
                addConflict(responses, operation.getOperationId());
                add(responses, "The import files, the database or the disk cannot be used",
                        ErrorCode.SOURCE_UNAVAILABLE, "The import folder cannot be read");
            }
            if (path.contains("{id}") || operation.getOperationId().equals("findPlace")) {
                add(responses, "There is no place with this id", ErrorCode.NOT_FOUND, "There is no place with this id");
            }
            if (operation.getRequestBody() != null) {
                add(responses, "More than `max_file_size` of the status", ErrorCode.PAYLOAD_TOO_LARGE,
                        "Maximum upload size exceeded");
                add(responses, "Neither JSON nor multipart/form-data", ErrorCode.UNSUPPORTED_MEDIA_TYPE,
                        "Content-Type 'text/plain' is not supported.");
                add(responses, "Nothing in the data can be used, or it is too much", ErrorCode.INVALID_DATA,
                        "The columns Id, Name and Point are required (Lat and Lng can be used instead of Point). The "
                                + "columns found are: Id, Name");
            }
            add(responses, "Too many requests. Try again after `Retry-After` seconds", ErrorCode.RATE_LIMITED,
                    "Too many requests. Try again in 3 seconds.")
                    .addHeaderObject(HttpHeaders.RETRY_AFTER,
                            new Header().description("Seconds to wait").schema(new IntegerSchema()));
            responses.setDefault(new ApiResponse().$ref("#/components/responses/" + PROBLEM));
        }));
    }

    private static void addConflict(ApiResponses responses, String operation) {
        String description = "Not possible with this source of the data, see `code`";
        switch (operation) {
            case "syncDataset" -> add(responses, description, ErrorCode.NO_DATA_SOURCE,
                    "No import folder or database is configured to sync from. Change the places through the API");
            case "deleteAllPlaces" -> add(responses, description, ErrorCode.DELETIONS_NOT_CONFIRMED,
                    "This deletes all places of the server and cannot be undone. Send confirm=true to delete them");
            case "replacePlaces" -> add(responses, description, ErrorCode.DELETIONS_NOT_CONFIRMED,
                    "3 places of the table places are not in this data and would be deleted. Send delete_missing=true "
                            + "to delete them, or add to the places instead");
            default -> add(responses, description, ErrorCode.DATASET_READ_ONLY,
                    "These places come from the import files (places.xlsx), remove them there and sync: HM-00001");
        }
    }

    /** @param code one that the status can have, for the example */
    private static ApiResponse add(ApiResponses responses, String description, ErrorCode code, String detail) {
        HttpStatus status = code.status();
        Map<String, Object> example = new LinkedHashMap<>();
        example.put("title", status.getReasonPhrase());
        example.put("status", status.value());
        example.put("detail", detail);
        example.put("code", code.name());
        if (code == ErrorCode.INVALID_PARAMETER) {
            example.put("parameter", detail.replaceFirst("(?:Required parameter ')?(\\w+).*", "$1"));
        }
        example.put("request_id", REQUEST_ID);
        Content content = problem();
        content.values().forEach(type -> type.setExample(example));
        ApiResponse response = new ApiResponse().description(description).content(content);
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
                .description("An error, as Problem Details of RFC 9457")
                .required(List.of("title", "status", "detail", "code", "request_id"))
                .addProperty("title", new StringSchema().description("Name of the status"))
                .addProperty("status", new IntegerSchema().description("The HTTP status"))
                .addProperty("detail", new StringSchema().description("What is wrong, for developers. Its wording can "
                        + "change"))
                .addProperty("code", code.description("What is wrong, for programs. It is stable"))
                .addProperty("request_id", new StringSchema().description("Finds the request in the logs of the server"))
                .addProperty("parameter", new StringSchema().description("The wrong query parameter, if any."));
    }
}
