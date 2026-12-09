package com.aerospace.inventory_service.security;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;

import java.util.Set;
import java.util.stream.Collectors;

// Reads the signer from the JWT-backed Authentication that JwtAuthenticationFilter sets.
//   username()    -> the JWT "sub" (login id)  e.g. "qa.priya"
//   displayName() -> the JWT "fullName" claim e.g. "Priya Sharma" (falls back to username)
//   signer()      -> both of the above plus the user's roles
public final class CurrentUser {

    private CurrentUser() {}

    public static String username(Authentication authentication) {
        if (authentication == null || authentication.getName() == null || authentication.getName().isBlank()) {
            throw new AccessDeniedException("No authenticated user on this request.");
        }
        return authentication.getName();
    }

    public static String displayName(Authentication authentication) {
        String username = username(authentication);
        return authentication.getDetails() instanceof String s && !s.isBlank() ? s : username;
    }

    public static Signer signer(Authentication authentication) {
        Set<String> roles = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .map(a -> a.startsWith("ROLE_") ? a.substring(5) : a)
                .collect(Collectors.toSet());
        return new Signer(username(authentication), displayName(authentication), roles);
    }
}
