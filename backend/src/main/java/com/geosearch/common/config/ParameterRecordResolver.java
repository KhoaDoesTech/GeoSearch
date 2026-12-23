package com.geosearch.common.config;

import io.swagger.v3.oas.annotations.Parameter;
import java.lang.reflect.Constructor;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.beans.BeanUtils;
import org.springframework.core.MethodParameter;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/**
 * Fills a {@link ParameterObject} record of texts with the query parameters that the {@link Parameter} annotations of
 * its components name, so that the documentation and the binding cannot differ. The names are read once per record:
 * the data binding of Spring parses all these annotations again for every request.
 */
final class ParameterRecordResolver implements HandlerMethodArgumentResolver {

    private final Map<Class<?>, Binding> bindings = new ConcurrentHashMap<>();

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.hasParameterAnnotation(ParameterObject.class) && parameter.getParameterType().isRecord();
    }

    @Override
    public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer container, NativeWebRequest request,
            WebDataBinderFactory binderFactory) {
        Binding binding = bindings.computeIfAbsent(parameter.getParameterType(), Binding::of);
        Object[] values = binding.names().stream().map(name -> value(request, name)).toArray();
        return BeanUtils.instantiateClass(binding.constructor(), values);
    }

    /** Null when it was not sent. All values when it was sent more than once, so that none is ignored in silence. */
    private static String value(NativeWebRequest request, String name) {
        String[] values = request.getParameterValues(name);
        return values == null ? null : String.join(",", values);
    }

    /** @param names of the query parameters, in the order of the constructor */
    private record Binding(Constructor<?> constructor, List<String> names) {

        static Binding of(Class<?> type) {
            RecordComponent[] components = type.getRecordComponents();
            Class<?>[] types = Arrays.stream(components).map(RecordComponent::getType).toArray(Class<?>[]::new);
            try {
                return new Binding(type.getDeclaredConstructor(types), Arrays.stream(components)
                        .map(component -> component.getAccessor().getAnnotation(Parameter.class).name())
                        .toList());
            } catch (NoSuchMethodException e) {
                throw new IllegalStateException(type + " has no canonical constructor", e);
            }
        }
    }
}
