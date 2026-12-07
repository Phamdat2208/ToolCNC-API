package com.toolcnc.api.repository;

import com.toolcnc.api.model.PasswordResetToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;

@Repository
public interface PasswordResetTokenRepository extends JpaRepository<PasswordResetToken, Long> {

    Optional<PasswordResetToken> findByTokenHash(String tokenHash);

    long countByUserIdAndCreatedAtAfter(Long userId, Instant after);

    /**
     * Atomically consumes a token. Returns 1 only for the single caller that wins the race
     * on an unconsumed, unexpired token; every other caller gets 0.
     */
    @Transactional
    @Modifying(clearAutomatically = true)
    @Query("UPDATE PasswordResetToken t SET t.consumedAt = :now "
            + "WHERE t.id = :id AND t.consumedAt IS NULL AND t.expiresAt > :now")
    int markConsumedIfUnused(@Param("id") Long id, @Param("now") Instant now);

    @Transactional
    @Modifying(clearAutomatically = true)
    @Query("UPDATE PasswordResetToken t SET t.consumedAt = :now "
            + "WHERE t.user.id = :userId AND t.consumedAt IS NULL")
    int consumeAllUnusedForUser(@Param("userId") Long userId, @Param("now") Instant now);

    /**
     * Deletes rows that expired at or before {@code cutoff}. Callers must pass a cutoff older than
     * the rate-limit window: recent rows (used, superseded or expired) are what
     * {@link #countByUserIdAndCreatedAtAfter} counts, so deleting them would reset a user's quota.
     */
    @Transactional
    @Modifying
    @Query("DELETE FROM PasswordResetToken t WHERE t.expiresAt <= :cutoff")
    int deleteExpired(@Param("cutoff") Instant cutoff);
}
