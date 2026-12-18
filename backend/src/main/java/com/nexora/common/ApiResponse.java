package com.nexora.common;

import java.time.Instant;
import java.util.Map;

public record ApiResponse<T>(boolean success, T data, Error error, Instant timestamp) {
    public record Error(String code, String message, Map<String, String> fields) {}

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(true, data, null, Instant.now());
    }

    public static ApiResponse<Void> fail(String code, String message, Map<String, String> fields) {
        return new ApiResponse<>(false, null, new Error(code, message, fields), Instant.now());
    }
}
