package com.aerospace.auth_service.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class UpdateUserProfileRequest {
    @Size(max = 150, message = "Full name must be at most 150 characters")
    private String fullName;     // blank/null clears it

    @Size(max = 64, message = "Badge number must be at most 64 characters")
    private String badgeNumber;  // blank/null clears it

    @Size(max = 60, message = "Citizenship country must be at most 60 characters")
    private String citizenshipCountry;

    @Size(max = 40, message = "Security clearance must be at most 40 characters")
    private String securityClearance; // STANDARD | EXPORT_CONTROLLED | ITAR_RESTRICTED

    private Boolean itarAuthorized;
}
