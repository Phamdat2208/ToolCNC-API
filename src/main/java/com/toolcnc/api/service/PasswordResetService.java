package com.toolcnc.api.service;

import com.toolcnc.api.exception.InvalidPasswordResetTokenException;

public interface PasswordResetService {

    /**
     * Starts a reset for the account registered with {@code email}.
     * <p>
     * Never reveals whether the account exists: an unknown email, an inactive account and a
     * provider failure all complete silently without throwing.
     */
    void requestReset(String email);

    /**
     * Sets a new password using a token previously mailed to the account owner. On success the
     * token (and every other unused token of the user) is consumed and all sessions are revoked.
     *
     * @throws InvalidPasswordResetTokenException for any invalid-token condition, without detail
     */
    void resetPassword(String rawToken, String newPassword);
}
