package com.aerospace.auth_service.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.Set;

@Data
public class AdminCreateUserRequest {

    @NotBlank(message = "Username is required")
    @Size(min = 3, max = 50, message = "Username must be between 3 and 50 characters")
    private String username;

    @NotBlank(message = "Password is required")
    @Size(min = 6, max = 100, message = "Password must be at least 6 characters")
    private String password;

    @NotBlank(message = "Email is required")
    @Email(message = "Email must be valid")
    private String email;

    @Size(max = 150, message = "Full name must be at most 150 characters")
    private String fullName; // optional

    @Size(max = 60, message = "Citizenship country must be at most 60 characters")
    private String citizenshipCountry; // optional (e.g. US, IN)

    @Size(max = 40, message = "Security clearance must be at most 40 characters")
    private String securityClearance; // optional: STANDARD | EXPORT_CONTROLLED | ITAR_RESTRICTED

    private Boolean itarAuthorized;

    @NotEmpty(message = "At least one role is required")
    private Set<String> roles;
}