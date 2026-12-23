package com.geosearch.support;

import com.geosearch.search.config.SearchProperties;
import com.geosearch.search.dto.SearchParameters;
import com.geosearch.search.model.SearchQuery;
import com.geosearch.search.service.SearchQueryFactory;
import io.swagger.v3.oas.annotations.Parameter;
import java.util.Arrays;
import java.util.Map;
import org.springframework.beans.BeanUtils;

/** Builds a search from the query parameters of a test, by their names in the URL. */
public final class Params {

    private Params() {
    }

    public static SearchQuery query(Map<String, String> values, SearchProperties properties) {
        Object[] arguments = Arrays.stream(SearchParameters.class.getRecordComponents())
                .map(component -> values.get(component.getAccessor().getAnnotation(Parameter.class).name()))
                .toArray();
        SearchParameters parameters = BeanUtils.instantiateClass(
                BeanUtils.getResolvableConstructor(SearchParameters.class), arguments);
        return new SearchQueryFactory(properties, SampleData.DIRECTORY).create(parameters);
    }
}
