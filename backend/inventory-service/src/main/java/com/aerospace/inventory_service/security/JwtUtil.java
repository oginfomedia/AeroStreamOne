package com.aerospace.inventory_service.security;  

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.List;

@Component
public class JwtUtil {

    @Value("${app.jwt.secret}")
    private String jwtSecret;

    private SecretKey getSigningKey() {
        return Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
    }

    public boolean validateToken(String token) {
        try {
            Jwts.parser().verifyWith(getSigningKey()).build().parseSignedClaims(token);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public String extractUsername(String token) {
        return getAllClaims(token).getSubject();
    }

    // Display name for signatures ("Priya Sharma"); null if the token has no fullName claim.
    public String extractFullName(String token) {
        return getAllClaims(token).get("fullName", String.class);
    }

    public List<String> extractRoles(String token) {
        return getAllClaims(token).get("roles", List.class);
    }

    public String extractSecurityClearance(String token) {
        String clearance = getAllClaims(token).get("securityClearance", String.class);
        return clearance != null && !clearance.isBlank() ? clearance : "STANDARD";
    }

    public boolean extractItarAuthorized(String token) {
        Boolean val = getAllClaims(token).get("itarAuthorized", Boolean.class);
        return Boolean.TRUE.equals(val);
    }

    public String extractCitizenshipCountry(String token) {
        return getAllClaims(token).get("citizenshipCountry", String.class);
    }

    private Claims getAllClaims(String token) {
        return Jwts.parser()
                .verifyWith(getSigningKey())
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}