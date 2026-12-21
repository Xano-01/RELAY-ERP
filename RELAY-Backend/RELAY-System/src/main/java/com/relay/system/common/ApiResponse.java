package com.relay.system.common;

import java.time.Instant;
import java.util.UUID;

public record ApiResponse<T>(Object code, String message, T data, String traceId, String timestamp) {
    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(0, "成功", data, UUID.randomUUID().toString(), Instant.now().toString());
    }
    public static ApiResponse<Void> error(String code, String message) {
        return new ApiResponse<>(code, message, null, UUID.randomUUID().toString(), Instant.now().toString());
    }
}
