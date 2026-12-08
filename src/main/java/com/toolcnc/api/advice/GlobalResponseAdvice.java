package com.toolcnc.api.advice;

import com.toolcnc.api.annotation.IgnoreResponseWrapper;
import com.toolcnc.api.dto.ApiResponse;
import org.springframework.core.MethodParameter;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.StringHttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(basePackages = "com.toolcnc.api.controller")
public class GlobalResponseAdvice implements ResponseBodyAdvice<Object> {

    @Override
    public boolean supports(MethodParameter returnType, Class<? extends HttpMessageConverter<?>> converterType) {
        if (StringHttpMessageConverter.class.isAssignableFrom(converterType)) {
            return false;
        }
        if (returnType.hasMethodAnnotation(IgnoreResponseWrapper.class)
                || returnType.getContainingClass().isAnnotationPresent(IgnoreResponseWrapper.class)) {
            return false;
        }
        Class<?> paramType = returnType.getParameterType();
        if (SseEmitter.class.isAssignableFrom(paramType)
                || Resource.class.isAssignableFrom(paramType)
                || byte[].class.isAssignableFrom(paramType)) {
            return false;
        }
        return true;
    }

    @Override
    public Object beforeBodyWrite(Object body,
                                  MethodParameter returnType,
                                  MediaType selectedContentType,
                                  Class<? extends HttpMessageConverter<?>> selectedConverterType,
                                  ServerHttpRequest request,
                                  ServerHttpResponse response) {
        if (body instanceof ApiResponse<?>
                || body instanceof SseEmitter
                || body instanceof Resource
                || body instanceof byte[]) {
            return body;
        }
        if (selectedContentType != null && MediaType.TEXT_HTML.isCompatibleWith(selectedContentType)) {
            return body;
        }
        return ApiResponse.success(body);
    }
}
