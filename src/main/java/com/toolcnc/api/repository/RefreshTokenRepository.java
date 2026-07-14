package com.toolcnc.api.repository;

import com.toolcnc.api.model.RefreshToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    List<RefreshToken> findByUserIdAndRevokedFalse(Long userId);

    @Modifying
    @Query("UPDATE RefreshToken r SET r.revoked = true WHERE r.user.id = :userId")
    void revokeAllByUserId(@Param("userId") Long userId);

    @Modifying
    @Query("DELETE FROM RefreshToken r WHERE r.revoked = true OR r.expiresAt <= :now")
    int deleteExpiredAndRevoked(@Param("now") java.time.Instant now);

    @Query("SELECT r FROM RefreshToken r WHERE r.tokenHash = :hash AND r.revoked = false AND r.expiresAt > CURRENT_TIMESTAMP")
    Optional<RefreshToken> findValidTokenByHash(@Param("hash") String hash);
}
