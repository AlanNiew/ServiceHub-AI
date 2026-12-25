package com.example.ai.common.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SensitiveMaskerTest {

    @Test
    void masksPersonalDataAndCredentialsInDiagnosticText() {
        String masked = SensitiveMasker.mask(
                "phone=13812345678 email=alice@example.com password=secret123 api_key: abc-123 "
                        + "Bearer eyJhbGciOiJIUzI1NiJ9.token.sig {\"password\":\"json-secret\"} "
                        + "Incorrect API key provided: sk-proj-12345678901234567890abcdef");

        assertTrue(masked.contains("138****5678"));
        assertTrue(masked.contains("a***@example.com"));
        assertTrue(masked.contains("password=[REDACTED]"));
        assertTrue(masked.contains("api_key: [REDACTED]"));
        assertTrue(masked.contains("Bearer [REDACTED]"));
        assertTrue(masked.contains("\"password\":\"[REDACTED]"));
        assertFalse(masked.contains("secret123"));
        assertFalse(masked.contains("json-secret"));
        assertFalse(masked.contains("abc-123"));
        assertFalse(masked.contains("eyJhbGciOiJIUzI1NiJ9"));
        assertFalse(masked.contains("sk-proj-12345678901234567890abcdef"));
    }
}
