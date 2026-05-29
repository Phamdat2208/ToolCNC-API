package com.toolcnc.api.controller;

import com.toolcnc.api.model.User;
import com.toolcnc.api.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/users")
@PreAuthorize("hasRole('ADMIN')")
public class AdminUserController {

    @Autowired
    private UserRepository userRepository;

    @GetMapping
    public ResponseEntity<List<User>> getAllUsers() {
        // Find all will automatically ignore the password field due to @JsonIgnore in User class
        return ResponseEntity.ok(userRepository.findAll());
    }

    @PostMapping("/{id}/lock")
    public ResponseEntity<User> lockUser(@PathVariable Long id) {
        return userRepository.findById(id)
                .map(user -> {
                    user.setStatus(com.toolcnc.api.model.UserStatus.LOCKED);
                    userRepository.save(user);
                    return ResponseEntity.ok(user);
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping("/{id}/unlock")
    public ResponseEntity<User> unlockUser(@PathVariable Long id) {
        return userRepository.findById(id)
                .map(user -> {
                    user.setStatus(com.toolcnc.api.model.UserStatus.ACTIVE);
                    userRepository.save(user);
                    return ResponseEntity.ok(user);
                })
                .orElse(ResponseEntity.notFound().build());
    }

    /**
     * Soft-delete: mark user as DELETED.
     */
    @DeleteMapping("/{id}")
    public ResponseEntity<Object> deleteUser(@PathVariable Long id) {
        return userRepository.findById(id)
                .map(user -> {
                    user.setStatus(com.toolcnc.api.model.UserStatus.DELETED);
                    userRepository.save(user);
                    return ResponseEntity.noContent().build();
                })
                .orElse(ResponseEntity.notFound().build());
    }
}
