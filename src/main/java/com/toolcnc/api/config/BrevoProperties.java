package com.toolcnc.api.config;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "brevo")
public record BrevoProperties(
        @NotBlank String apiKey,
        @NotBlank String apiUrl,
        @NotBlank @Email String senderEmail,
        @NotBlank String senderName,
        @Positive int timeoutMs) {
}
