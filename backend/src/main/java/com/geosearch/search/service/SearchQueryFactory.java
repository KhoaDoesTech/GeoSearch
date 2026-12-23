package com.geosearch.search.service;

import static com.geosearch.search.service.RequestValues.invalid;
import static com.geosearch.search.service.RequestValues.number;

import com.geosearch.common.exception.ApiException;
import com.geosearch.common.exception.ErrorCode;
import com.geosearch.geography.model.AdminAreas;
import com.geosearch.geography.service.AdminDirectory;
import com.geosearch.place.model.DisplayType;
import com.geosearch.place.model.GeoPoint;
import com.geosearch.search.config.SearchProperties;
import com.geosearch.search.dto.SearchParameters;
import com.geosearch.search.dto.WeightOverrides;
import com.geosearch.search.model.ResultLimit;
import com.geosearch.search.model.ScoringWeights;
import com.geosearch.search.model.SearchCriteria;
import com.geosearch.search.model.SearchQuery.Circle;
import com.geosearch.search.model.SearchQuery;
import com.geosearch.search.model.SearchResult.Source;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/** Turns the query parameters of a request into a checked search. Every mistake gets its own message. */
@Component
public class SearchQueryFactory {

    private static final int MAX_TEXT_LENGTH = 200;
    /** About the length of Vietnam. */
    private static final int MAX_RADIUS_METERS = 2_000_000;
    private static final Pattern CATEGORY_CODES = Pattern.compile("[0-9A-Za-z,-]{1,100}");
    private static final List<String> LAYERS = List.of("POI", "ADDRESS", "VILLAGE", "WARD", "DIST", "CITY", "STREET");

    private final ScoringWeights weights;
    private final SearchProperties.Results results;
    private final AdminDirectory directory;

    public SearchQueryFactory(SearchProperties properties, AdminDirectory directory) {
        this.weights = properties.weights();
        this.results = properties.results();
        this.directory = directory;
    }

    /** With the configured weights. */
    public SearchQuery create(SearchParameters parameters) {
        return create(parameters, weights);
    }

    /** With weights of the request in the place of configured ones. */
    public SearchQuery create(SearchParameters parameters, WeightOverrides overrides) {
        return create(parameters, apply(overrides));
    }

    private SearchQuery create(SearchParameters parameters, ScoringWeights used) {
        String text = checkText(parameters.text());
        List<String> layers = layers(parameters.layers());
        Integer city = RequestValues.positiveInteger("cityId", parameters.cityId());
        Integer district = RequestValues.positiveInteger("distId", parameters.distId());
        Integer ward = RequestValues.positiveInteger("wardId", parameters.wardId());
        String newUnits = RequestValues.oneOf("admin_new", parameters.adminNew(), List.of("true", "false"));
        AdminAreas wanted = AdminAreas.UNKNOWN;
        if (city != null || district != null || ward != null) {
            // Both sources have to read the ids in the same way, and VietMap does not document what it assumes.
            boolean old = newUnits == null ? directory.isOld(city, district, ward) : newUnits.equals("false");
            newUnits = String.valueOf(!old);
            wanted = directory.wanted(city, district, ward, old);
        }
        DisplayType displayType = displayType(parameters.displayType());
        GeoPoint center = RequestValues.point("circle_center", parameters.circleCenter());
        Integer radiusMeters =
                RequestValues.positiveInteger("circle_radius", parameters.circleRadius(), MAX_RADIUS_METERS);
        if (radiusMeters != null && center == null) {
            throw invalid("circle_radius", "circle_radius needs circle_center");
        }
        if (center != null && radiusMeters == null) {
            throw invalid("circle_center", "circle_center needs circle_radius");
        }
        SearchQuery.PriorityMode mode =
                RequestValues.choice("priority_mode", parameters.priorityMode(), SearchQuery.PriorityMode.class);

        Map<String, Object> filters = new LinkedHashMap<>();
        filters.put("display_type", displayType.code());
        filters.put("cityId", city);
        filters.put("distId", district);
        filters.put("wardId", ward);
        filters.put("circle_center", center);
        filters.put("circle_radius", radiusMeters);
        filters.put("cats", categories(parameters.cats()));
        filters.put("layers", layers.isEmpty() ? null : String.join(",", layers));
        filters.put("admin_new", newUnits);

        return new SearchQuery(
                text,
                SearchCriteria.of(text, RequestValues.point("focus", parameters.focus()), wanted, used),
                displayType,
                radiusMeters == null ? null : new Circle(center, radiusMeters / 1000.0),
                sources(parameters.sources(), layers),
                asText(filters),
                RequestValues.choice("priority", parameters.priority(), Source.class),
                mode == null ? SearchQuery.PriorityMode.TOP : mode,
                limit(parameters.limit()));
    }

    private ScoringWeights apply(WeightOverrides overrides) {
        try {
            return weights.with(
                    number("text_weight", overrides.text()),
                    number("phrase_weight", overrides.phrase()),
                    number("distance_weight", overrides.distance()),
                    number("region_weight", overrides.region()),
                    number("exact_weight", overrides.exact()),
                    number("half_distance_km", overrides.halfDistanceKm()));
        } catch (IllegalArgumentException e) {
            throw new ApiException(ErrorCode.INVALID_PARAMETER, e.getMessage());
        }
    }

    private static String checkText(String text) {
        if (text == null) {
            throw invalid("text", "Required parameter 'text' is not present.");
        }
        if (text.length() > MAX_TEXT_LENGTH) {
            throw invalid("text", "text must be at most " + MAX_TEXT_LENGTH + " characters");
        }
        return text;
    }

    private ResultLimit limit(String parameter) {
        Integer value = RequestValues.positiveInteger("limit", parameter, results.maxLimit());
        return new ResultLimit(value == null ? results.defaultLimit() : value, results.minSourceShare());
    }

    private static List<String> layers(String parameter) {
        String value = RequestValues.text(parameter);
        if (value == null) {
            return List.of();
        }
        List<String> layers = Arrays.stream(value.split(","))
                .map(layer -> layer.strip().toUpperCase(Locale.ROOT))
                .filter(layer -> !layer.isEmpty())
                .toList();
        if (!LAYERS.containsAll(layers)) {
            throw invalid("layers", "layers must be a comma separated list of " + String.join(", ", LAYERS));
        }
        return layers;
    }

    /**
     * Both sources unless the request names some. The places of the dataset are all points of interest, so layers without
     * POI leave them out.
     */
    private static Set<Source> sources(String parameter, List<String> layers) {
        String value = RequestValues.text(parameter);
        Set<Source> sources = value == null ? EnumSet.allOf(Source.class) : EnumSet.noneOf(Source.class);
        if (value != null) {
            for (String code : value.split(",", -1)) {
                sources.add(RequestValues.constant(Source.class, code)
                        .orElseThrow(() ->
                                invalid("sources", "sources must be dataset, vietmap or dataset,vietmap")));
            }
        }
        if (!layers.isEmpty() && !layers.contains("POI")) {
            sources.remove(Source.DATASET);
        }
        return sources;
    }

    /** As it was typed unless the request says otherwise. */
    private static DisplayType displayType(String parameter) {
        List<String> codes = Arrays.stream(DisplayType.values()).map(DisplayType::code).toList();
        String code = RequestValues.oneOf("display_type", parameter, codes);
        return code == null ? DisplayType.AS_WRITTEN : DisplayType.values()[codes.indexOf(code)];
    }

    private static String categories(String parameter) {
        String categories = RequestValues.text(parameter);
        if (categories != null && !CATEGORY_CODES.matcher(categories).matches()) {
            throw invalid("cats", "cats must be category codes separated by commas, for example 1002-1");
        }
        return categories;
    }

    /** Parameters for VietMap, without those that were not sent. */
    private static Map<String, String> asText(Map<String, Object> values) {
        Map<String, String> text = new LinkedHashMap<>();
        values.forEach((name, value) -> {
            if (value != null) {
                text.put(name, value.toString());
            }
        });
        return text;
    }
}
