package com.toolcnc.api.repository;

import com.toolcnc.api.model.User;
import com.toolcnc.api.model.UserStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByUsername(String username);
    Boolean existsByUsername(String username);
    Boolean existsByEmail(String email);
    /** List (not Optional): the DB collation may be case-sensitive, so case variants can coexist. */
    List<User> findAllByEmailIgnoreCase(String email);
    Page<User> findByStatus(UserStatus status, Pageable pageable);
    long countByStatus(UserStatus status);
}
