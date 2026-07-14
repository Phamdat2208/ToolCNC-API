package com.toolcnc.api.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class JwtResponse {
    private String token;
    private String username;
    private String role;
    private String status;
    @Builder.Default
    private long expiresIn = 1800; // 30 minutes in seconds
}
