package com.example.ai.tool;

/**
 * Raised when tool arguments violate the tool schema. Carries a stable error code.
 */
public class ToolValidationException extends RuntimeException {

    private final String errorCode;

    public ToolValidationException(String errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public String errorCode() {
        return errorCode;
    }
}
