package com.toolcnc.api.service;

import com.toolcnc.api.model.RefreshToken;
import com.toolcnc.api.model.User;

public interface RefreshTokenService {

    /**
     * Creates a new refresh token for the user.
     * @param user the user to create token for
     * @return the raw (unhashed) token string - caller must send to client via cookie
     */
    String createRefreshToken(User user);

    /**
     * Validates a refresh token and returns the RefreshToken entity if valid.
     * @param rawToken the raw token from cookie
     * @return the RefreshToken if valid
     * @throws RuntimeException if token is invalid, expired, or revoked
     */
    RefreshToken validateRefreshToken(String rawToken);

    /**
     * Rotates the refresh token: revokes old token and creates new one.
     * @param oldRawToken the current token being used
     * @return the new raw token
     * @throws RuntimeException if old token is invalid
     */
    String rotateRefreshToken(String oldRawToken);

    /**
     * Revokes all refresh tokens for a user (used on logout or password change).
     * @param userId the user ID
     */
    void revokeAllUserTokens(Long userId);

    /**
     * Revokes a specific refresh token.
     * @param token the RefreshToken entity to revoke
     */
    void revokeToken(RefreshToken token);

    /**
     * Cleanup expired or revoked refresh tokens from storage.
     * @param now the current timestamp used for deletion comparison
     */
    void cleanupExpiredTokens(java.time.Instant now);

    /**
     * Gets the hashed version of a raw token for comparison.
     * @param rawToken the raw token
     * @return SHA-256 hash
     */
    String hashToken(String rawToken);

    /**
     * Extracts username from a valid refresh token without revoking it.
     * @param rawToken the raw token from cookie
     * @return the username associated with the token
     * @throws RuntimeException if token is invalid
     */
    String getUsernameFromRefreshToken(String rawToken);
}
