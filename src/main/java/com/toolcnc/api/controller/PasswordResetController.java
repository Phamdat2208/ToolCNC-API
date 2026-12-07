package com.toolcnc.api.controller;

import com.toolcnc.api.dto.ForgotPasswordRequest;
import com.toolcnc.api.dto.ResetPasswordRequest;
import com.toolcnc.api.exception.InvalidPasswordResetTokenException;
import com.toolcnc.api.service.PasswordResetService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Public endpoints (already covered by {@code permitAll} on {@code /api/v1/auth/**}).
 * Contains no business rules: validation, then delegation to {@link PasswordResetService}.
 */
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class PasswordResetController {

    static final String FORGOT_PASSWORD_MESSAGE =
            "Nếu email tồn tại trong hệ thống, hướng dẫn đặt lại mật khẩu đã được gửi.";
    static final String RESET_SUCCESS_MESSAGE = "Đặt lại mật khẩu thành công.";
    static final String INVALID_TOKEN_MESSAGE = "Liên kết không hợp lệ hoặc đã hết hạn";

    private final PasswordResetService passwordResetService;

    /** Always answers with the same message so the response never reveals whether the email exists. */
    @PostMapping("/forgot-password")
    public ResponseEntity<Map<String, String>> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        passwordResetService.requestReset(request.getEmail());
        return ResponseEntity.ok(Map.of("message", FORGOT_PASSWORD_MESSAGE));
    }

    @PostMapping("/reset-password")
    public ResponseEntity<Map<String, String>> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        passwordResetService.resetPassword(request.getToken(), request.getNewPassword());
        return ResponseEntity.ok(Map.of("message", RESET_SUCCESS_MESSAGE));
    }

    @ExceptionHandler(InvalidPasswordResetTokenException.class)
    public ResponseEntity<Map<String, String>> handleInvalidToken() {
        return ResponseEntity.badRequest().body(Map.of(
                "error", InvalidPasswordResetTokenException.ERROR_CODE,
                "message", INVALID_TOKEN_MESSAGE));
    }
}
