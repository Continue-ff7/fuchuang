package com.fuchang.common;



public class BusinessException extends RuntimeException {
    private final int status;

    public BusinessException(int status, String message) {
        super(message);
        this.status = status;
    }

    /** 取得业务异常对应的 HTTP 状态码。 */
    public int status() { return status; }
}
