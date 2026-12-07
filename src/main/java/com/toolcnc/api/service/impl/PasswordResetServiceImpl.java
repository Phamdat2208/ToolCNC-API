package com.toolcnc.api.service.impl;

import com.toolcnc.api.config.AppProperties;
import com.toolcnc.api.config.AsyncConfig;
import com.toolcnc.api.exception.EmailDeliveryException;
import com.toolcnc.api.exception.InvalidPasswordResetTokenException;
import com.toolcnc.api.model.PasswordResetToken;
import com.toolcnc.api.model.User;
import com.toolcnc.api.model.UserStatus;
import com.toolcnc.api.repository.PasswordResetTokenRepository;
import com.toolcnc.api.repository.UserRepository;
import com.toolcnc.api.security.TokenCacheService;
import com.toolcnc.api.security.TokenHasher;
import com.toolcnc.api.service.EmailSender;
import com.toolcnc.api.service.PasswordResetService;
import com.toolcnc.api.service.RefreshTokenService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

/**
 * Logging rule for this class: never log the token, the reset link or the email address.
 * Only {@code userId} and a short reason may appear in logs.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class PasswordResetServiceImpl implements PasswordResetService {

    private static final int TOKEN_BYTES = 32;
    private static final Duration REQUEST_WINDOW = Duration.ofHours(1);
    private static final String CLEANUP_CRON = "0 30 3 * * *";
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final String RESET_PATH_WITH_TOKEN_FRAGMENT = "/reset-password#token=";
    private static final String EMAIL_SUBJECT = "ToolCNC - Đặt lại mật khẩu";
    private static final String EMAIL_BODY_TEMPLATE = """
            Xin chào,

            Chúng tôi nhận được yêu cầu đặt lại mật khẩu cho tài khoản ToolCNC của bạn.
            Bấm vào liên kết dưới đây để đặt mật khẩu mới (liên kết có hiệu lực %d phút và chỉ dùng được một lần):

            %s

            Nếu bạn không yêu cầu, hãy bỏ qua email này. Mật khẩu của bạn sẽ không thay đổi.
            """;

    private final UserRepository userRepository;
    private final PasswordResetTokenRepository tokenRepository;
    private final TokenHasher tokenHasher;
    private final EmailSender emailSender;
    private final AppProperties appProperties;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenService refreshTokenService;
    private final TokenCacheService tokenCacheService;

    /**
     * Runs on a bounded executor so the HTTP response time never depends on whether the account
     * exists. Any failure is logged by class name only and never reaches the caller.
     * <p>
     * Intentionally not {@code @Transactional}: the email call is an HTTP request and must not
     * hold one of the (only 5) Hikari connections while it waits on the network.
     */
    @Override
    @Async(AsyncConfig.PASSWORD_RESET_EXECUTOR)
    public void requestReset(String email) {
        try {
            processResetRequest(email);
        } catch (RuntimeException e) {
            // Class name only: exception messages may echo request data (email) or SQL.
            log.error("Password reset request failed: {}", e.getClass().getSimpleName());
        }
    }

    /** Deletes rows that expired before the rate-limit window, so recent rows keep counting. */
    public int cleanupExpiredTokens(Instant now) {
        int deleted = tokenRepository.deleteExpired(now.minus(REQUEST_WINDOW));
        log.info("Cleaned up {} expired password reset tokens", deleted);
        return deleted;
    }

    @Scheduled(cron = CLEANUP_CRON)
    public void cleanupExpiredTokensDaily() {
        cleanupExpiredTokens(Instant.now());
    }

    @Override
    @Transactional
    public void resetPassword(String rawToken, String newPassword) {
        PasswordResetToken token = tokenRepository.findByTokenHash(tokenHasher.sha256Hex(rawToken))
                .orElseThrow(() -> invalidToken("unknown token"));

        Instant now = Instant.now();
        if (!token.isValid(now)) {
            throw invalidToken("token consumed or expired");
        }
        User tokenOwner = token.getUser();
        if (tokenOwner.getStatus() != UserStatus.ACTIVE) {
            throw invalidToken("account not active");
        }

        Long userId = tokenOwner.getId();
        if (tokenRepository.markConsumedIfUnused(token.getId(), now) == 0) {
            throw invalidToken("token already consumed by a concurrent request");
        }

        // Reload: the conditional UPDATE above clears the persistence context.
        User user = userRepository.findById(userId)
                .orElseThrow(() -> invalidToken("account no longer exists"));
        user.setPassword(passwordEncoder.encode(newPassword));
        userRepository.save(user);

        tokenRepository.consumeAllUnusedForUser(userId, now);
        refreshTokenService.revokeAllUserTokens(userId);
        tokenCacheService.invalidateToken(user.getUsername());
        log.info("Password reset completed: userId={}", userId);
    }

    private void processResetRequest(String email) {
        Optional<User> eligibleUser = findEligibleUser(email);
        if (eligibleUser.isEmpty()) {
            return;
        }
        User user = eligibleUser.get();
        if (hasReachedRequestLimit(user)) {
            log.debug("Password reset rate limited: userId={}", user.getId());
            return;
        }
        String rawToken = issueToken(user);
        sendResetEmail(user, rawToken);
    }

    private boolean hasReachedRequestLimit(User user) {
        Instant windowStart = Instant.now().minus(REQUEST_WINDOW);
        long recentRequests = tokenRepository.countByUserIdAndCreatedAtAfter(user.getId(), windowStart);
        return recentRequests >= appProperties.passwordReset().maxRequestsPerHour();
    }

    private Optional<User> findEligibleUser(String email) {
        List<User> matches = userRepository.findAllByEmailIgnoreCase(email.trim());
        if (matches.size() > 1) {
            // The DB collation may be case-sensitive, so case variants of one address can coexist.
            log.warn("Password reset skipped: {} accounts share the same email", matches.size());
            return Optional.empty();
        }
        if (matches.isEmpty()) {
            return Optional.empty();
        }
        User user = matches.get(0);
        return user.getStatus() == UserStatus.ACTIVE ? Optional.of(user) : Optional.empty();
    }

    private String issueToken(User user) {
        Instant now = Instant.now();
        tokenRepository.consumeAllUnusedForUser(user.getId(), now);

        String rawToken = generateRawToken();
        tokenRepository.save(PasswordResetToken.builder()
                .tokenHash(tokenHasher.sha256Hex(rawToken))
                .user(user)
                .expiresAt(now.plus(tokenTtlMinutes(), ChronoUnit.MINUTES))
                .build());
        return rawToken;
    }

    private void sendResetEmail(User user, String rawToken) {
        String body = String.format(EMAIL_BODY_TEMPLATE, tokenTtlMinutes(), buildResetLink(rawToken));
        try {
            emailSender.send(user.getEmail(), EMAIL_SUBJECT, body);
            log.info("Password reset email sent: userId={}", user.getId());
        } catch (EmailDeliveryException e) {
            log.warn("Password reset email failed: userId={} status={}", user.getId(), e.getStatusCode());
        }
    }

    private String buildResetLink(String rawToken) {
        String baseUrl = appProperties.frontendBaseUrl().replaceAll("/+$", "");
        return baseUrl + RESET_PATH_WITH_TOKEN_FRAGMENT + rawToken;
    }

    private int tokenTtlMinutes() {
        return appProperties.passwordReset().tokenTtlMinutes();
    }

    private static String generateRawToken() {
        byte[] randomBytes = new byte[TOKEN_BYTES];
        SECURE_RANDOM.nextBytes(randomBytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
    }

    private static InvalidPasswordResetTokenException invalidToken(String reason) {
        log.warn("Password reset rejected: {}", reason);
        return new InvalidPasswordResetTokenException();
    }
}
