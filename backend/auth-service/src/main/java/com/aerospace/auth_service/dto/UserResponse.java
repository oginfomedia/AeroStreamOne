package com.aerospace.auth_service.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.time.LocalDateTime;
import java.util.Set;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserResponse {
    private Long id;
    private String username;
    private String email;
    private Set<String> roles;
    private Boolean enabled;
    private String badgeNumber;
    private String fullName;
    private String citizenshipCountry;
    private String securityClearance;
    private Boolean itarAuthorized;
    private LocalDateTime createdAt;
}
