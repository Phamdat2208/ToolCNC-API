package com.toolcnc.api.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "app")
public record AppProperties(
        @NotBlank String frontendBaseUrl,
        @Valid @NotNull PasswordReset passwordReset) {

    public record PasswordReset(
            @Positive int tokenTtlMinutes,
            @Positive int maxRequestsPerHour) {
    }
}
