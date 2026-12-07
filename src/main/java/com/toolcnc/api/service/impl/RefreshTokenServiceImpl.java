package com.toolcnc.api.service.impl;

import com.toolcnc.api.model.RefreshToken;
import com.toolcnc.api.model.User;
import com.toolcnc.api.repository.RefreshTokenRepository;
import com.toolcnc.api.security.TokenHasher;
import com.toolcnc.api.service.RefreshTokenService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class RefreshTokenServiceImpl implements RefreshTokenService {

    private final RefreshTokenRepository refreshTokenRepository;
    private final TokenHasher tokenHasher;

    @Value("${jwt.refresh-expiration-ms:604800000}") // 7 days default
    private long refreshExpirationMs;


    @Override
    public String createRefreshToken(User user) {
        String rawToken = UUID.randomUUID().toString();
        String hashedToken = hashToken(rawToken);

        RefreshToken refreshToken = RefreshToken.builder()
                .tokenHash(hashedToken)
                .user(user)
                .expiresAt(Instant.now().plus(refreshExpirationMs, ChronoUnit.MILLIS))
                .revoked(false)
                .build();

        refreshTokenRepository.save(refreshToken);
        return rawToken;
    }

    @Override
    @Transactional
    public RefreshToken validateRefreshToken(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new RuntimeException("INVALID_REFRESH_TOKEN");
        }

        String hashedToken = hashToken(rawToken);
        RefreshToken token = refreshTokenRepository.findByTokenHash(hashedToken)
                .orElseThrow(() -> new RuntimeException("INVALID_REFRESH_TOKEN"));

        if (token.getRevoked()) {
            throw new RuntimeException("INVALID_REFRESH_TOKEN");
        }

        if (token.getReplacedByToken() != null) {
            throw new RuntimeException("INVALID_REFRESH_TOKEN");
        }

        if (token.isExpired()) {
            throw new RuntimeException("REFRESH_TOKEN_EXPIRED");
        }

        return token;
    }

    @Override
    @Transactional
    public String rotateRefreshToken(String oldRawToken) {
        RefreshToken oldToken = validateRefreshToken(oldRawToken);

        // Revoke the old token
        oldToken.setRevoked(true);

        // Create new token
        String newRawToken = UUID.randomUUID().toString();
        String newHashedToken = hashToken(newRawToken);

        RefreshToken newToken = RefreshToken.builder()
                .tokenHash(newHashedToken)
                .user(oldToken.getUser())
                .expiresAt(Instant.now().plus(refreshExpirationMs, ChronoUnit.MILLIS))
                .revoked(false)
                .build();

        refreshTokenRepository.save(newToken);

        // Link old token to new token
        oldToken.setReplacedByToken(newToken);
        refreshTokenRepository.save(oldToken);

        return newRawToken;
    }

    @Override
    @Transactional
    public void revokeAllUserTokens(Long userId) {
        refreshTokenRepository.findByUserIdAndRevokedFalse(userId)
                .forEach(token -> {
                    token.setRevoked(true);
                    refreshTokenRepository.save(token);
                });
    }

    @Override
    @Transactional
    public void revokeToken(RefreshToken token) {
        token.setRevoked(true);
        refreshTokenRepository.save(token);
    }

    @Override
    @Transactional
    public void cleanupExpiredTokens(Instant now) {
        int deleted = refreshTokenRepository.deleteExpiredAndRevoked(now);
        log.info("Cleaned up {} expired/revoked refresh tokens", deleted);
    }

    // @Scheduled(cron = "0 0 3 * * *")
    // @Transactional
    // public void cleanupExpiredTokens() {
    //     cleanupExpiredTokens(Instant.now());
    // }

    @Override
    public String hashToken(String rawToken) {
        return tokenHasher.sha256Hex(rawToken);
    }

    @Override
    public String getUsernameFromRefreshToken(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new RuntimeException("INVALID_REFRESH_TOKEN");
        }

        String hashedToken = hashToken(rawToken);
        RefreshToken token = refreshTokenRepository.findByTokenHash(hashedToken)
                .orElseThrow(() -> new RuntimeException("INVALID_REFRESH_TOKEN"));

        if (token.getRevoked()) {
            throw new RuntimeException("INVALID_REFRESH_TOKEN");
        }

        if (token.getReplacedByToken() != null) {
            throw new RuntimeException("INVALID_REFRESH_TOKEN");
        }

        if (token.isExpired()) {
            throw new RuntimeException("REFRESH_TOKEN_EXPIRED");
        }

        return token.getUser().getUsername();
    }
}
