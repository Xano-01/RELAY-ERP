package com.relay.mdm;

import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;

@RestControllerAdvice
public class ApiErrors {
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(ApiErrors.class);
    @ExceptionHandler(MdmException.class)
    ResponseEntity<ApiResponse<Void>> business(MdmException e) {
        return ResponseEntity.status(e.status).body(ApiResponse.error(e.code,e.getMessage()));
    }
    @ExceptionHandler(DuplicateKeyException.class)
    ResponseEntity<ApiResponse<Void>> duplicate() {
        return ResponseEntity.status(409).body(ApiResponse.error("MDM.DUPLICATE","编码、名称或唯一档案信息已被使用"));
    }
    @ExceptionHandler({HttpMessageNotReadableException.class, org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class})
    ResponseEntity<ApiResponse<Void>> invalid() {
        return ResponseEntity.badRequest().body(ApiResponse.error("MDM.VALIDATION","请求参数不正确"));
    }
    @ExceptionHandler(DataAccessException.class)
    ResponseEntity<ApiResponse<Void>> data(DataAccessException e) {
        LOG.warn("MDM database operation failed ({})", e.getClass().getSimpleName());
        return ResponseEntity.status(503).body(ApiResponse.error("MDM.DATA.UNAVAILABLE","基础资料数据库暂不可用"));
    }
}
