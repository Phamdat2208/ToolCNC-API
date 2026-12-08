package com.toolcnc.api.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.toolcnc.api.exception.ErrorCode;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ApiResponse<T> {

    private boolean success;
    private String code;
    private String message;
    private T data;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Map<String, String> errors;

    private String timestamp;

    public static <T> ApiResponse<T> success(T data) {
        return success(data, "Thành công");
    }

    public static <T> ApiResponse<T> success(T data, String message) {
        return ApiResponse.<T>builder()
                .success(true)
                .code("SUCCESS")
                .message(message)
                .data(data)
                .timestamp(OffsetDateTime.now().toString())
                .build();
    }

    public static ApiResponse<Void> error(ErrorCode errorCode, String customMessage, Map<String, String> errors) {
        String resolvedMessage = (customMessage != null && !customMessage.isBlank())
                ? customMessage
                : errorCode.getDefaultMessage();

        return ApiResponse.<Void>builder()
                .success(false)
                .code(errorCode.getCode())
                .message(resolvedMessage)
                .data(null)
                .errors(errors)
                .timestamp(OffsetDateTime.now().toString())
                .build();
    }
}
