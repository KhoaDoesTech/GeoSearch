package com.geosearch.dataset.controller;

import com.geosearch.common.config.OpenApiConfig;
import com.geosearch.common.config.WebConfig;
import com.geosearch.common.exception.ApiException;
import com.geosearch.common.exception.ErrorCode;
import com.geosearch.dataset.dto.DatasetChangeResponse;
import com.geosearch.dataset.dto.DatasetStatusResponse;
import com.geosearch.dataset.service.DatasetService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.parameters.RequestBody;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.MultipartConfigElement;
import jakarta.servlet.http.HttpServletRequest;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StreamUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * The places of the dataset. A change is sent as a .xlsx, .csv or .json file in multipart/form-data, or as a JSON array
 * of objects with the same columns. Who may change them is set by {@code SecurityConfig}.
 */
@RestController
@RequestMapping(path = WebConfig.API + "/dataset", version = WebConfig.V1)
@Tag(name = "Dataset", description = "Your places: see, add, update, delete and reload them")
public class DatasetController {

    private static final Logger log = LoggerFactory.getLogger(DatasetController.class);
    /** Of one request that removes several ids. */
    private static final int MAX_IDS = 1_000;
    private static final String NOT_FOUND = "There is no place with this id";
    private static final String COLUMNS = """
            Columns: `Id`, `Name` and `Point` (`"lat,lng"`, in Vietnam also `"lng,lat"`) or `Lat` and `Lng` are required, `Address` is optional. \
            Every other column is kept and returned by `GET /api/v1/dataset/places/{id}`, not by a search. Column names \
            ignore case, accents, spaces and `_`, and the Vietnamese `Mã`, `Tên`, `Địa chỉ`, `Tọa độ`, `Vĩ độ`, `Kinh độ` work too. Rows that cannot be used are \
            skipped and listed in the response.""";
    private static final String REPLACE = """
            Makes the places managed by the API equal to the sent ones: places that are not sent are removed. With a \
            database this deletes rows, which must be confirmed with `delete_missing=true`, otherwise the request fails \
            with `DELETIONS_NOT_CONFIRMED`, and columns that are not sent keep their value. Places of the import files \
            stay.

            """ + COLUMNS;
    private static final String UPSERT = """
            Adds new places and replaces those with the same `Id`. Rows with the same `Id` are one place with several \
            names. With a database, rows are updated or inserted in one transaction, and columns that are not sent keep \
            their value; the extra fields kept in a `payload` column are replaced together. A place that has or gets \
            several names is written anew, so send every column of it.

            """ + COLUMNS;
    private static final String EXAMPLE = """
            {"Id": "HM-00001", "Name": "Nhà Thuốc Hoa Mai Trần Phú", "Point": "10.757,106.676",
             "Address": "197 Trần Phú, Phường 4, Quận 5, TP HCM", "Phone": "028 0000 1234"}""";
    private static final String ROWS = "[" + EXAMPLE + "]";
    private static final String ID = "Id of the place, as in your data";
    private static final String FILE = "One `.xlsx`, `.csv` or `.json` file, up to `max_file_size` of the status";
    private static final String DELETE_MISSING = "With a database, `true` confirms that rows which are not sent are "
            + "deleted. Not needed without one";

    private final DatasetService dataset;
    private final long maxSize;
    /** Where files wait. */
    private final Path uploads;

    public DatasetController(DatasetService dataset, MultipartConfigElement uploads) {
        this.dataset = dataset;
        this.maxSize = uploads.getMaxFileSize();
        this.uploads = Path.of(uploads.getLocation());
    }

    @Operation(operationId = "getDatasetStatus", summary = "Status", description = "How many places are searched, "
            + "where changes are kept, and whether the import files or database were read.")
    @GetMapping
    public DatasetStatusResponse status() {
        DatasetService.Status status = dataset.status();
        return new DatasetStatusResponse(status.places(), status.updatedAt(),
                status.storage().name().toLowerCase(Locale.ROOT), status.hasSource(), status.files(), status.syncedAt(),
                status.syncError(), status.skippedRows(), maxSize);
    }

    @Operation(operationId = "syncDataset", summary = "Reload", description = """
            Reads the files of the import folder and the database again and indexes what changed. Call it after the data \
            was changed outside this API, for example by a nightly job. When the database or every file cannot be read, \
            the places stay as they were; one unreadable file keeps its last content and is listed as row 0.

            With several instances of the server, call it on each one.""",
            security = @SecurityRequirement(name = OpenApiConfig.ADMIN_KEY))
    @PostMapping("/sync")
    public DatasetChangeResponse sync() {
        return dataset.sync();
    }

    @Operation(operationId = "replacePlaces", summary = "Replace all", description = REPLACE,
            security = @SecurityRequirement(name = OpenApiConfig.ADMIN_KEY))
    @PutMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public DatasetChangeResponse replace(@Parameter(description = FILE) @RequestParam MultipartFile file,
            @Parameter(description = DELETE_MISSING)
            @RequestParam(name = "delete_missing", defaultValue = "false") boolean deleteMissing) throws IOException {
        return change("Replaced", file::transferTo, data -> dataset.replace(data, deleteMissing));
    }

    @Operation(operationId = "replacePlaces", summary = "Replace all", description = REPLACE,
            security = @SecurityRequirement(name = OpenApiConfig.ADMIN_KEY),
            requestBody = @RequestBody(required = true, content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    array = @ArraySchema(schema = @Schema(type = "object", example = EXAMPLE)))))
    @PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public DatasetChangeResponse replace(HttpServletRequest request,
            @Parameter(description = DELETE_MISSING)
            @RequestParam(name = "delete_missing", defaultValue = "false") boolean deleteMissing) throws IOException {
        return change("Replaced", bodyOf(request), data -> dataset.replaceJson(data, deleteMissing));
    }

    @Operation(operationId = "upsertPlaces", summary = "Add or update", description = UPSERT,
            security = @SecurityRequirement(name = OpenApiConfig.ADMIN_KEY))
    @PostMapping(path = "/places", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public DatasetChangeResponse upsert(@Parameter(description = FILE) @RequestParam MultipartFile file) throws IOException {
        return change("Added or updated", file::transferTo, dataset::upsert);
    }

    @Operation(operationId = "upsertPlaces", summary = "Add or update", description = UPSERT,
            security = @SecurityRequirement(name = OpenApiConfig.ADMIN_KEY),
            requestBody = @RequestBody(required = true, content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    array = @ArraySchema(schema = @Schema(type = "object", example = EXAMPLE)))))
    @PostMapping(path = "/places", consumes = MediaType.APPLICATION_JSON_VALUE)
    public DatasetChangeResponse upsert(HttpServletRequest request) throws IOException {
        return change("Added or updated", bodyOf(request), dataset::upsertJson);
    }

    @Operation(operationId = "getPlace", summary = "Get place",
            description = """
                    Every column of one of your places, as text and with the names of your data: also those that search \
                    results do not have, such as a phone number or opening hours. A place with several names has one \
                    row for each of them.

                    Like searching, this needs no key. So do not load columns that users must not see.""")
    @ApiResponse(responseCode = "200", description = "The rows of the place", useReturnTypeSchema = true,
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    examples = @ExampleObject(name = "One name", value = ROWS)))
    @GetMapping("/places/{id}")
    public List<Map<String, String>> find(@Parameter(description = ID, example = "HM-00001") @PathVariable String id) {
        List<Map<String, String>> rows = dataset.find(id);
        if (rows.isEmpty()) {
            throw new ApiException(ErrorCode.NOT_FOUND, NOT_FOUND);
        }
        return rows;
    }

    @Operation(operationId = "findPlace", summary = "Get place of any id",
            description = "The same for an id with `/`, `\\`, `;` or `%`, which a path cannot hold.")
    @ApiResponse(responseCode = "200", description = "The rows of the place", useReturnTypeSchema = true,
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    examples = @ExampleObject(name = "One name", value = ROWS)))
    @GetMapping("/places")
    public List<Map<String, String>> findByParameter(
            @Parameter(description = ID, example = "HM-00001") @RequestParam String id) {
        return find(id);
    }

    @Operation(operationId = "deletePlace", summary = "Delete place", description = "Removes a place with all its "
            + "names. Places of the import files are removed in their file instead. An id with `/`, `\\`, `;` or `%` "
            + "is removed with `DELETE /api/v1/dataset/places?id=`.",
            security = @SecurityRequirement(name = OpenApiConfig.ADMIN_KEY))
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @DeleteMapping("/places/{id}")
    public void remove(@Parameter(description = ID, example = "HM-00001") @PathVariable String id) {
        if (removed(List.of(id)).removed() == 0) {
            throw new ApiException(ErrorCode.NOT_FOUND, NOT_FOUND);
        }
    }

    /** {@code ?id=a&id=b}. Every value is one id, also when it holds a comma. */
    @Operation(operationId = "deletePlaces", summary = "Delete places",
            description = "Removes several places. Ids that are not there are ignored.",
            security = @SecurityRequirement(name = OpenApiConfig.ADMIN_KEY),
            parameters = @Parameter(name = "id", in = ParameterIn.QUERY, required = true,
                    description = "Given once per place. The whole URL can have about 8,000 characters",
                    array = @ArraySchema(schema = @Schema(type = "string"), minItems = 1, maxItems = MAX_IDS)))
    @DeleteMapping("/places")
    public DatasetChangeResponse removeAll(@Parameter(hidden = true) @RequestParam
            MultiValueMap<String, String> parameters) {
        List<String> ids = parameters.getOrDefault("id", List.of());
        if (ids.isEmpty() || ids.size() > MAX_IDS) {
            throw ApiException.invalidParameter("id", "id must be given 1 to " + MAX_IDS + " times");
        }
        return removed(ids);
    }

    @Operation(operationId = "deleteAllPlaces", summary = "Delete all", description = "Removes every place that the "
            + "API manages, in the database or on the server. After that only VietMap is searched. It cannot be undone "
            + "and has to be confirmed. Places of the import files stay until their file is taken away and the data is "
            + "reloaded.",
            security = @SecurityRequirement(name = OpenApiConfig.ADMIN_KEY))
    @DeleteMapping
    public DatasetChangeResponse clear(@Parameter(description = "Must be `true`, otherwise the request fails with "
            + "`DELETIONS_NOT_CONFIRMED`") @RequestParam(defaultValue = "false") boolean confirm)
            throws IOException {
        DatasetChangeResponse change = dataset.clear(confirm);
        log.info("Deleted all places: {} places now, {} removed", change.places(), change.removed());
        return change;
    }

    private interface Body {
        void saveTo(File file) throws IOException;
    }

    private interface Change {
        DatasetChangeResponse with(Path file) throws IOException;
    }

    /**
     * Everything is on the disk before the change begins: it waits there for its turn without taking memory, and the
     * client does not have to stay until it is made.
     */
    private DatasetChangeResponse change(String what, Body body, Change change) throws IOException {
        Path file = Files.createTempFile(Files.createDirectories(uploads), "geosearch-", ".tmp");
        try {
            body.saveTo(file.toFile());
            long size = Files.size(file);
            return logged(what, size, change.with(file));
        } finally {
            Files.deleteIfExists(file);
        }
    }

    private Body bodyOf(HttpServletRequest request) {
        return file -> {
            try (OutputStream out = new FileOutputStream(file)) {
                // The end is included, so this is one byte more than allowed.
                if (StreamUtils.copyRange(request.getInputStream(), out, 0, maxSize) > maxSize) {
                    throw new ApiException(ErrorCode.PAYLOAD_TOO_LARGE, "Maximum upload size exceeded");
                }
            }
        };
    }

    private DatasetChangeResponse removed(List<String> ids) {
        DatasetChangeResponse change = dataset.remove(ids);
        log.info("Deleted {} ids: {} places now, {} removed", ids.size(), change.places(), change.removed());
        return change;
    }

    private static DatasetChangeResponse logged(String what, long bytes, DatasetChangeResponse change) {
        log.info("{} places from {} bytes: {} places now, {} added, {} replaced, {} removed, {} rows skipped", what,
                bytes, change.places(), change.added(), change.replaced(), change.removed(), change.skipped());
        return change;
    }
}
