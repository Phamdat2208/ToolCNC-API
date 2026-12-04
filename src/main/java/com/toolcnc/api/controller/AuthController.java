package com.toolcnc.api.controller;

import com.toolcnc.api.dto.JwtResponse;
import com.toolcnc.api.dto.LoginRequest;
import com.toolcnc.api.dto.ProfileUpdateRequest;
import com.toolcnc.api.dto.RegisterRequest;
import com.toolcnc.api.model.Role;
import com.toolcnc.api.model.User;
import com.toolcnc.api.model.UserStatus;
import com.toolcnc.api.repository.UserRepository;
import com.toolcnc.api.security.CustomUserDetailsService;
import com.toolcnc.api.security.JwtUtil;
import com.toolcnc.api.security.TokenCacheService;
import com.toolcnc.api.security.SseService;
import com.toolcnc.api.service.RefreshTokenService;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtUtil jwtUtil;

    @Autowired
    private CustomUserDetailsService userDetailsService;

    @Autowired
    private TokenCacheService tokenCacheService;

    @Autowired
    private SseService sseService;

    @Autowired
    private RefreshTokenService refreshTokenService;

    @Value("${jwt.expiration:1800000}")
    private int jwtExpirationMs;

    private static final String REFRESH_TOKEN_COOKIE_NAME = "refresh_token";
    private static final int REFRESH_TOKEN_MAX_AGE = 7 * 24 * 60 * 60;

    @PostMapping("/register")
    public ResponseEntity<?> registerUser(@Valid @RequestBody RegisterRequest registerRequest) {
        if (userRepository.existsByUsername(registerRequest.getUsername())) {
            return ResponseEntity.badRequest().body(Map.of("message", "Error: Username is already taken!"));
        }

        if (userRepository.existsByEmail(registerRequest.getEmail())) {
            return ResponseEntity.badRequest().body(Map.of("message", "Error: Email is already in use!"));
        }

        // Create new user's account
        User user = User.builder()
                .username(registerRequest.getUsername())
                .email(registerRequest.getEmail())
                .password(passwordEncoder.encode(registerRequest.getPassword()))
                .role(Role.CUSTOMER) // Default role
                .status(UserStatus.ACTIVE)
                .build();

        userRepository.save(user);

        return ResponseEntity.ok(Map.of("message", "User registered successfully!"));
    }

    @PostMapping("/login")
    public ResponseEntity<?> authenticateUser(@Valid @RequestBody LoginRequest loginRequest,
                                              HttpServletResponse response) {

        Optional<User> userOpt = userRepository.findByUsername(loginRequest.getUsername());

        if (userOpt.isEmpty() || !passwordEncoder.matches(loginRequest.getPassword(), userOpt.get().getPassword())) {
            return ResponseEntity.status(401).body(Map.of("message", "Incorrect username or password"));
        }

        User user = userOpt.get();
        if (user.getStatus() == UserStatus.LOCKED) {
            return ResponseEntity.status(403).body(Map.of("message", "Tài khoản đã bị khóa"));
        }
        if (user.getStatus() == UserStatus.DELETED) {
            return ResponseEntity.status(404).body(Map.of("message", "User not found"));
        }
        final org.springframework.security.core.userdetails.UserDetails userDetails =
                userDetailsService.loadUserByUsername(user.getUsername());

        if (!loginRequest.isForceLogin() && tokenCacheService.hasActiveSession(user.getUsername())) {
            return ResponseEntity.status(409).body(Map.of(
                    "error_code", "CONCURRENT_LOGIN_DETECTED",
                    "message", "Tài khoản này đang được đăng nhập ở một nơi khác, bạn có muốn tiếp tục?"
            ));
        }

        // If force login, send logout event to previous session
        if (loginRequest.isForceLogin() && tokenCacheService.hasActiveSession(user.getUsername())) {
            sseService.sendLogoutEvent(user.getUsername());
        }

        // Revoke all existing refresh tokens for this user (single session)
        refreshTokenService.revokeAllUserTokens(user.getId());

        final String jwt = jwtUtil.generateToken(userDetails);
        tokenCacheService.saveActiveToken(user.getUsername(), jwt, jwtUtil.getJwtExpirationMs());

        // Create refresh token and set HTTP-only cookie
        String refreshToken = refreshTokenService.createRefreshToken(user);
        addRefreshTokenCookie(response, refreshToken);

        return ResponseEntity.ok(JwtResponse.builder()
                .token(jwt)
                .username(user.getUsername())
                .role(user.getRole().name())
                .status(user.getStatus().name())
                .expiresIn(jwtExpirationMs / 1000)
                .build());
    }

    @PostMapping("/refresh")
    public ResponseEntity<?> refreshToken(HttpServletRequest request, HttpServletResponse response) {
        String refreshToken = extractRefreshTokenFromCookie(request);

        if (refreshToken == null) {
            return ResponseEntity.status(401).body(Map.of(
                    "error", "INVALID_REFRESH_TOKEN",
                    "message", "Refresh token không hợp lệ hoặc đã hết hạn"
            ));
        }

        try {
            // Get username from refresh token first (before rotation invalidates it)
            String username = refreshTokenService.getUsernameFromRefreshToken(refreshToken);

            // Rotate the refresh token (revokes old, creates new)
            String newRefreshToken = refreshTokenService.rotateRefreshToken(refreshToken);

            // Generate new access token
            org.springframework.security.core.userdetails.UserDetails userDetails =
                    userDetailsService.loadUserByUsername(username);
            String newAccessToken = jwtUtil.generateToken(userDetails);
            tokenCacheService.saveActiveToken(username, newAccessToken, jwtUtil.getJwtExpirationMs());

            // Add new refresh token cookie
            addRefreshTokenCookie(response, newRefreshToken);

            return ResponseEntity.ok(Map.of(
                    "token", newAccessToken,
                    "expiresIn", jwtExpirationMs / 1000
            ));
        } catch (RuntimeException e) {
            return ResponseEntity.status(401).body(Map.of(
                    "error", "INVALID_REFRESH_TOKEN",
                    "message", "Refresh token không hợp lệ hoặc đã hết hạn"
            ));
        }
    }

    @PostMapping("/logout")
    public ResponseEntity<?> logoutUser(HttpServletRequest request, HttpServletResponse response) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && !"anonymousUser".equals(auth.getName())) {
            // Revoke all refresh tokens for this user
            userRepository.findByUsername(auth.getName())
                    .ifPresent(user -> refreshTokenService.revokeAllUserTokens(user.getId()));

            tokenCacheService.invalidateToken(auth.getName());
        }

        // Clear refresh token cookie
        clearRefreshTokenCookie(response);

        return ResponseEntity.ok(Map.of("message", "Logged out successfully!"));
    }

    @GetMapping("/me")
    public ResponseEntity<?> getCurrentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getName())) {
            return ResponseEntity.status(401).body(Map.of("message", "Unauthorized"));
        }

        Optional<User> userOpt = userRepository.findByUsername(auth.getName());
        if (userOpt.isEmpty()) {
            return ResponseEntity.status(404).body(Map.of("message", "User not found"));
        }

        User user = userOpt.get();
        return ResponseEntity.ok(Map.of(
                "id", user.getId(),
                "username", user.getUsername(),
                "email", user.getEmail(),
                "fullName", user.getFullName() != null ? user.getFullName() : "",
                "phone", user.getPhone() != null ? user.getPhone() : "",
                "role", user.getRole().name(),
                "status", user.getStatus() != null ? user.getStatus().name() : ""
        ));
    }

    @PutMapping("/profile")
    public ResponseEntity<?> updateProfile(@RequestBody ProfileUpdateRequest profileRequest) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getName())) {
            return ResponseEntity.status(401).body(Map.of("message", "Unauthorized"));
        }

        Optional<User> userOpt = userRepository.findByUsername(auth.getName());
        if (userOpt.isEmpty()) {
            return ResponseEntity.status(404).body(Map.of("message", "User not found"));
        }

        User user = userOpt.get();
        user.setFullName(profileRequest.getFullName());
        user.setPhone(profileRequest.getPhone());
        userRepository.save(user);

        return ResponseEntity.ok(Map.of(
                "message", "Profile updated successfully!",
                "fullName", user.getFullName(),
                "phone", user.getPhone()
        ));
    }

    @GetMapping("/stream")
    public SseEmitter streamEvents() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getName())) {
            throw new RuntimeException("Unauthorized");
        }
        return sseService.createEmitter(auth.getName());
    }

    private String extractRefreshTokenFromCookie(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies != null) {
            for (Cookie cookie : cookies) {
                if (REFRESH_TOKEN_COOKIE_NAME.equals(cookie.getName())) {
                    return cookie.getValue();
                }
            }
        }
        return null;
    }

    private void addRefreshTokenCookie(HttpServletResponse response, String refreshToken) {
        Cookie cookie = new Cookie(REFRESH_TOKEN_COOKIE_NAME, refreshToken);
        cookie.setHttpOnly(true);
        cookie.setSecure(true); // Set to true in production (requires HTTPS)
        cookie.setPath("/api/v1/auth/refresh");
        cookie.setMaxAge(REFRESH_TOKEN_MAX_AGE);
        cookie.setAttribute("SameSite", "Strict");
        response.addCookie(cookie);
    }

    private void clearRefreshTokenCookie(HttpServletResponse response) {
        Cookie cookie = new Cookie(REFRESH_TOKEN_COOKIE_NAME, "");
        cookie.setHttpOnly(true);
        cookie.setSecure(true);
        cookie.setPath("/api/v1/auth/refresh");
        cookie.setMaxAge(0);
        cookie.setAttribute("SameSite", "Strict");
        response.addCookie(cookie);
    }
}
