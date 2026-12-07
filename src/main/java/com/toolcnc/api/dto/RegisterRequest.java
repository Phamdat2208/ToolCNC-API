package com.toolcnc.api.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class RegisterRequest {
    @NotBlank(message = "Username is required")
    private String username;

    @Email(message = "Email is not valid")
    @NotBlank(message = "Email is required")
    private String email;

    @NotBlank(message = "Password is required")
    @Size(min = PasswordRules.PASSWORD_MIN_LENGTH, message = "Password must be at least 8 characters long")
    @Pattern(
        regexp = PasswordRules.PASSWORD_REGEX,
        message = PasswordRules.PASSWORD_PATTERN_MESSAGE
    )
    private String password;
}
