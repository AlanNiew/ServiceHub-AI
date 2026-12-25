package com.example.ai.chat;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LlmInvokerRetryTest {

    @Test
    void retriesTransientProviderAndNetworkFailures() {
        assertTrue(LlmInvoker.isRetryable(new ResourceAccessException("connection reset")));
        assertTrue(LlmInvoker.isRetryable(HttpServerErrorException.create(HttpStatus.SERVICE_UNAVAILABLE,
                "unavailable", null, null, null)));
        assertTrue(LlmInvoker.isRetryable(new IllegalStateException("wrapped", new IOException("socket closed"))));
    }

    @Test
    void doesNotRetryRequestOrValidationFailures() {
        assertFalse(LlmInvoker.isRetryable(new IllegalArgumentException("bad prompt")));
        assertFalse(LlmInvoker.isRetryable(new IllegalStateException("invalid request")));
    }
}
