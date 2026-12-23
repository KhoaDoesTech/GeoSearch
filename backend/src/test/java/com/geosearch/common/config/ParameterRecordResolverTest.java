package com.geosearch.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import io.swagger.v3.oas.annotations.Parameter;
import org.junit.jupiter.api.Test;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.core.MethodParameter;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.ServletWebRequest;

class ParameterRecordResolverTest {

    private final ParameterRecordResolver resolver = new ParameterRecordResolver();

    private record Paging(@Parameter(name = "page_size") String size, @Parameter(name = "page") String page) {
    }

    @SuppressWarnings("unused")
    private static void endpoint(@ParameterObject Paging documented, Paging undocumented) {
    }

    private static MethodParameter parameter(int index) throws NoSuchMethodException {
        return new MethodParameter(
                ParameterRecordResolverTest.class.getDeclaredMethod("endpoint", Paging.class, Paging.class), index);
    }

    private Object bind(String query) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        for (String pair : query.split("&")) {
            request.addParameter(pair.substring(0, pair.indexOf('=')), pair.substring(pair.indexOf('=') + 1));
        }
        return resolver.resolveArgument(parameter(0), null, new ServletWebRequest(request), null);
    }

    @Test
    void fillsTheRecordByTheDocumentedNames() throws Exception {
        assertThat(bind("page=2&page_size=10&other=x")).isEqualTo(new Paging("10", "2"));
        assertThat(bind("size=10&page=")).isEqualTo(new Paging(null, ""));
    }

    @Test
    void aRepeatedParameterIsNotIgnored() throws Exception {
        assertThat(bind("page=1&page=2")).isEqualTo(new Paging(null, "1,2"));
    }

    @Test
    void onlyBindsDocumentedRecords() throws Exception {
        assertThat(resolver.supportsParameter(parameter(0))).isTrue();
        assertThat(resolver.supportsParameter(parameter(1))).isFalse();
    }
}
