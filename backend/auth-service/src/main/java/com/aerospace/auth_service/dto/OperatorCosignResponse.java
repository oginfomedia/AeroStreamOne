package com.aerospace.auth_service.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OperatorCosignResponse {
    private String signOffToken;
    private String username;
    private String fullName;
    private String badgeNumber;
    private Instant expiresAt;
}
