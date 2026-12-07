package com.toolcnc.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class ResetPasswordRequest {

    private static final int MAX_TOKEN_LENGTH = 128;

    @NotBlank(message = "Token is required")
    @Size(max = MAX_TOKEN_LENGTH, message = "Token is too long")
    private String token;

    @NotBlank(message = "Password is required")
    @Size(min = PasswordRules.PASSWORD_MIN_LENGTH, message = "Password must be at least 8 characters long")
    @Pattern(
        regexp = PasswordRules.PASSWORD_REGEX,
        message = PasswordRules.PASSWORD_PATTERN_MESSAGE
    )
    private String newPassword;
}
