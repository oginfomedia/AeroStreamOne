package com.aerospace.qa_service.security;   // adjust package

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

    // Real name from the login token (null for tokens issued before full names existed)
    public String extractFullName(String token) {
        return getAllClaims(token).get("fullName", String.class);
    }

    public List<String> extractRoles(String token) {
        return getAllClaims(token).get("roles", List.class);
    }

    // Verifies signature + expiry and returns the claims; throws (e.g. ExpiredJwtException) otherwise
    public Claims parseClaims(String token) {
        return getAllClaims(token);
    }

    private Claims getAllClaims(String token) {
        return Jwts.parser()
                .verifyWith(getSigningKey())
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}