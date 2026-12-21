package com.relay.system.common;

import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ApiExceptionHandler {
    @ExceptionHandler(ApiException.class)
    ResponseEntity<ApiResponse<Void>> handle(ApiException e) {
        return ResponseEntity.status(e.status()).body(ApiResponse.error(e.code(), e.getMessage()));
    }
    @ExceptionHandler(DuplicateKeyException.class)
    ResponseEntity<ApiResponse<Void>> duplicate() {
        return ResponseEntity.status(409).body(ApiResponse.error("SYS.DUPLICATE", "编码、路由或字典值已存在"));
    }
    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class})
    ResponseEntity<ApiResponse<Void>> invalid() {
        return ResponseEntity.badRequest().body(ApiResponse.error("SYS.VALIDATION", "请求参数不正确"));
    }
    @ExceptionHandler(DataAccessException.class)
    ResponseEntity<ApiResponse<Void>> dataError() {
        return ResponseEntity.status(503).body(ApiResponse.error("AUTH.CHECK.UNAVAILABLE", "数据服务暂不可用"));
    }
}
