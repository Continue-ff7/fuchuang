package com.fuchang.common;

import com.fuchang.dto.Result;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
public class ApiExceptionHandler {
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<Result<Void>> oversized() {
        return ResponseEntity.status(413).body(Result.fail("上传图片不能超过 5 MB"));
    }

    private static final Logger LOG = LoggerFactory.getLogger(ApiExceptionHandler.class);

    /** 将可预期的业务异常转换为对应 HTTP 状态和统一 Result。 */
    @ExceptionHandler(BusinessException.class)
    ResponseEntity<Result<Void>> business(BusinessException error) {
        return ResponseEntity.status(error.status()).body(Result.fail(error.getMessage()));
    }

    /** 将请求字段校验错误转换为 400，并返回首个字段的提示。 */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<Result<Void>> validation(MethodArgumentNotValidException error) {
        var field = error.getBindingResult().getFieldErrors().get(0);
        return ResponseEntity.badRequest().body(Result.fail(field.getField() + " " + field.getDefaultMessage()));
    }

    /** 将数据库唯一约束冲突转换为 409，提示记录重复。 */
    @ExceptionHandler(DuplicateKeyException.class)
    ResponseEntity<Result<Void>> duplicate(DuplicateKeyException error) {
        return ResponseEntity.status(409).body(Result.fail("记录已存在，请刷新后重试"));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class,
            MethodArgumentTypeMismatchException.class})
    /** 处理 JSON、日期、数字等参数格式错误，返回 400。 */
    ResponseEntity<Result<Void>> malformed(Exception error) {
        return ResponseEntity.badRequest().body(Result.fail("参数格式错误，请检查数字、日期和必填字段"));
    }

    /** 记录未预期异常的堆栈，对前端返回统一 500 提示。 */
    @ExceptionHandler(Exception.class)
    ResponseEntity<Result<Void>> unexpected(Exception error) {
        LOG.error("Request failed", error);
        return ResponseEntity.internalServerError().body(Result.fail("服务暂时不可用，请稍后重试"));
    }

    @ExceptionHandler({RedisConnectionFailureException.class,
            QueryTimeoutException.class})
    /** 将 Redis 连接失败等异常转换为 503；详情缓存自身的降级由缓存服务处理。 */
    ResponseEntity<Result<Void>> redisUnavailable(Exception error) {
        LOG.warn("Redis 登录服务不可用", error);
        return ResponseEntity.status(503).body(Result.fail("登录服务暂时不可用，请检查 Redis 连接"));
    }
}
