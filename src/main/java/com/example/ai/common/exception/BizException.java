package com.example.ai.common.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Business exception carrying an HTTP status. Handled centrally by {@link GlobalExceptionHandler}.
 */
@Getter
public class BizException extends RuntimeException {

    private final int status;
    private final String errorCode;

    public BizException(int status, String message) {
        this(status, message, null);
    }

    public BizException(int status, String message, String errorCode) {
        super(message);
        this.status = status;
        this.errorCode = errorCode;
    }

    public static BizException badRequest(String message) {
        return new BizException(HttpStatus.BAD_REQUEST.value(), message, "BAD_REQUEST");
    }

    public static BizException unauthorized(String message) {
        return new BizException(HttpStatus.UNAUTHORIZED.value(), message, "UNAUTHORIZED");
    }

    public static BizException forbidden(String message) {
        return new BizException(HttpStatus.FORBIDDEN.value(), message, "FORBIDDEN");
    }

    public static BizException notFound(String message) {
        return new BizException(HttpStatus.NOT_FOUND.value(), message, "NOT_FOUND");
    }

    public static BizException conflict(String message) {
        return new BizException(HttpStatus.CONFLICT.value(), message, "CONFLICT");
    }

    public static BizException internal(String message) {
        return new BizException(HttpStatus.INTERNAL_SERVER_ERROR.value(), message, "INTERNAL_ERROR");
    }

    public static BizException tooManyRequests(String message) {
        return new BizException(HttpStatus.TOO_MANY_REQUESTS.value(), message, "TOO_MANY_REQUESTS");
    }
}
