package com.toolcnc.api.exception;

/**
 * Thrown for every invalid-token condition (unknown, consumed, expired, inactive user).
 * Deliberately carries no detail so callers cannot tell the cases apart.
 */
public class InvalidPasswordResetTokenException extends RuntimeException {

    public static final String ERROR_CODE = "INVALID_RESET_TOKEN";

    public InvalidPasswordResetTokenException() {
        super(ERROR_CODE);
    }
}
