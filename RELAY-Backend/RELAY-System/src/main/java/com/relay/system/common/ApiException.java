package com.relay.system.common;

public class ApiException extends RuntimeException {
    private final int status;
    private final String code;
    public ApiException(int status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }
    public int status() { return status; }
    public String code() { return code; }
    public static ApiException bad(String message) { return new ApiException(400, "SYS.VALIDATION", message); }
    public static ApiException forbidden() { return new ApiException(403, "AUTH.ACCESS.DENIED", "权限不足"); }
    public static ApiException conflict(String message) { return new ApiException(409, "SYS.VERSION.CONFLICT", message); }
}
