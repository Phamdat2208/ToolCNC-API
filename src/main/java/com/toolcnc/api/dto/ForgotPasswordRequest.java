package com.toolcnc.api.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class ForgotPasswordRequest {

    @NotBlank(message = "Email is required")
    @Email(message = "Email is not valid")
    private String email;

    /** Trims on binding so a pasted address with stray spaces still passes {@code @Email}. */
    public void setEmail(String email) {
        this.email = email == null ? null : email.trim();
    }
}
