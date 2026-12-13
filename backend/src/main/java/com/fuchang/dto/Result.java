package com.fuchang.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

/** 接口统一响应，沿用黑马点评 success/errorMsg/data/total 结构。 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Result<T>(boolean success, String errorMsg, T data, Long total) {
    /** 组装成功响应；有参数时携带业务数据，无参数时只返回成功标记。 */
    public static <T> Result<T> ok(T data) {
        return new Result<>(true, null, data, null);
    }

    /** 组装成功响应；有参数时携带业务数据，无参数时只返回成功标记。 */
    public static Result<Void> ok() {
        return new Result<>(true, null, null, null);
    }

    /** 组装失败响应，向前端提供可展示的错误消息。 */
    public static <T> Result<T> fail(String errorMsg) {
        return new Result<>(false, errorMsg, null, null);
    }
}
