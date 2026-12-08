package com.toolcnc.api.controller;

import com.toolcnc.api.dto.AdminUserDTO;
import com.toolcnc.api.exception.BusinessException;
import com.toolcnc.api.exception.ErrorCode;
import com.toolcnc.api.model.UserStatus;
import com.toolcnc.api.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/users")
@PreAuthorize("hasRole('ADMIN')")
public class AdminUserController {

    @Autowired
    private UserRepository userRepository;

    @GetMapping
    public ResponseEntity<Page<AdminUserDTO>> getAllUsers(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String status) {
        int safePage = Math.max(0, page);
        int safeSize = size > 0 ? size : 10;
        Pageable pageable = PageRequest.of(safePage, safeSize, Sort.by("id").ascending());

        if (status == null || status.isBlank() || "ALL".equalsIgnoreCase(status.trim())) {
            return ResponseEntity.ok(userRepository.findAll(pageable).map(AdminUserDTO::fromEntity));
        }

        try {
            UserStatus userStatus = UserStatus.valueOf(status.trim().toUpperCase());
            return ResponseEntity.ok(userRepository.findByStatus(userStatus, pageable).map(AdminUserDTO::fromEntity));
        } catch (IllegalArgumentException e) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "Trạng thái người dùng không hợp lệ");
        }
    }

    @PostMapping("/{id}/lock")
    public ResponseEntity<AdminUserDTO> lockUser(@PathVariable Long id) {
        return userRepository.findById(id)
                .map(user -> {
                    user.setStatus(UserStatus.LOCKED);
                    return ResponseEntity.ok(AdminUserDTO.fromEntity(userRepository.save(user)));
                })
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy người dùng"));
    }

    @PostMapping("/{id}/unlock")
    public ResponseEntity<AdminUserDTO> unlockUser(@PathVariable Long id) {
        return userRepository.findById(id)
                .map(user -> {
                    user.setStatus(UserStatus.ACTIVE);
                    return ResponseEntity.ok(AdminUserDTO.fromEntity(userRepository.save(user)));
                })
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy người dùng"));
    }

    /**
     * Soft-delete: mark user as DELETED.
     */
    @DeleteMapping("/{id}")
    public ResponseEntity<Object> deleteUser(@PathVariable Long id) {
        return userRepository.findById(id)
                .map(user -> {
                    user.setStatus(UserStatus.DELETED);
                    userRepository.save(user);
                    return ResponseEntity.noContent().build();
                })
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy người dùng"));
    }
}
