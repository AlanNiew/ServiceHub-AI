package com.example.ai.common.exception;

/**
 * Raised when an API rate limit is exceeded (HTTP 429).
 */
public class RateLimitExceededException extends BizException {

    public RateLimitExceededException(String message) {
        super(429, message, "RATE_LIMITED");
    }
}
