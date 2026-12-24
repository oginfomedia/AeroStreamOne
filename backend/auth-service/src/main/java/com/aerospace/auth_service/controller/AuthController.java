package com.aerospace.auth_service.controller;

import com.aerospace.auth_service.dto.*;
import com.aerospace.auth_service.service.AuthService;
import com.aerospace.auth_service.service.OperatorSignOffService;
import com.aerospace.auth_service.service.PasswordResetService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final PasswordResetService passwordResetService;
    private final OperatorSignOffService operatorSignOffService;

    // AS9100 dual sign-off: the logged-in QA user's session calls this with the OPERATOR's
    // credentials (username+password, or scanned badge+password). Returns a 5-minute,
    // single-batch co-sign token that qa-service verifies when the inspection is submitted.
    @PreAuthorize("hasAnyRole('QA_INSPECTOR','MANAGER','ADMIN')")
    @PostMapping("/cosign")
    public ResponseEntity<OperatorCosignResponse> cosign(@Valid @RequestBody OperatorCosignRequest request,
                                                         Authentication authentication) {
        return ResponseEntity.ok(operatorSignOffService.cosign(request, authentication.getName()));
    }

    // Step 3B: Required Inspection Item (RII) — independent second stamp for critical operations.
    @PreAuthorize("isAuthenticated()")
    @PostMapping("/rii-cosign")
    public ResponseEntity<OperatorCosignResponse> riiCosign(@Valid @RequestBody RiiCosignRequest request,
                                                            Authentication authentication) {
        return ResponseEntity.ok(operatorSignOffService.riiCosign(request, authentication.getName()));
    }

    @PostMapping("/register")
    public ResponseEntity<UserResponse> register(@Valid @RequestBody RegisterRequest request) {
        UserResponse response = authService.register(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        AuthResponse response = authService.login(request);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/refresh-token")
    public ResponseEntity<AuthResponse> refreshToken(@Valid @RequestBody RefreshTokenRequest request) {
        AuthResponse response = authService.refreshToken(request);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@Valid @RequestBody LogoutRequest request) {
        authService.logout(request);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/validate")
    public ResponseEntity<TokenValidationResponse> validateToken(@Valid @RequestBody TokenValidationRequest request) {
        TokenValidationResponse response = authService.validateToken(request);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/forgot-password")
    public ResponseEntity<Void> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        passwordResetService.requestReset(request.getEmail());
        return ResponseEntity.ok().build();
    }

    @PostMapping("/reset-password")
    public ResponseEntity<Void> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        passwordResetService.resetPassword(request.getToken(), request.getNewPassword());
        return ResponseEntity.ok().build();
    }

    @GetMapping("/me")
    public ResponseEntity<UserResponse> getMyProfile(Authentication authentication) {
        return ResponseEntity.ok(authService.getMyProfile(authentication.getName()));
    }

    @PostMapping("/change-password")
    public ResponseEntity<Void> changePassword(@Valid @RequestBody ChangePasswordRequest request,
                                               Authentication authentication) {
        authService.changePassword(authentication.getName(), request);
        return ResponseEntity.ok().build();
    }
}
