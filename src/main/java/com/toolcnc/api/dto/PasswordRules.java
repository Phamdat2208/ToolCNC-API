package com.toolcnc.api.dto;

/** Password policy shared by every request that accepts a new password. */
public final class PasswordRules {

    public static final int PASSWORD_MIN_LENGTH = 8;

    public static final String PASSWORD_REGEX =
            "^(?=.*[A-Z])(?=.*[a-z])(?=.*\\d)(?=.*[@$!%*?&])[A-Za-z\\d@$!%*?&]+$";

    public static final String PASSWORD_PATTERN_MESSAGE =
            "Password must include uppercase, lowercase, number and special character";

    private PasswordRules() {
    }
}
