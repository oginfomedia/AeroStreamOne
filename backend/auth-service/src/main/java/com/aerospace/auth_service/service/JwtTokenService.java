package com.aerospace.auth_service.service;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

@Service
public class JwtTokenService {

    @Value("${app.jwt.secret}")
    private String secretKey;

    @Value("${app.jwt.expiration-ms}")
    private long jwtExpiration;

    public String extractUsername(String token) {
        return extractClaim(token, Claims::getSubject);
    }

    public <T> T extractClaim(String token, Function<Claims, T> claimsResolver) {
        final Claims claims = extractAllClaims(token);
        return claimsResolver.apply(claims);
    }

    public String generateToken(String username, String email, Set<String> roles) {
        return generateToken(username, email, roles, null);
    }

    // Overload used for SUPPLIER logins — bakes supplierId into the token so every
    // downstream service can scope a request without trusting a client-supplied ID.
    public String generateToken(String username, String email, Set<String> roles, Long supplierId) {
        return generateToken(username, email, roles, supplierId, null);
    }

    // fullName (optional) lets other services record "who" by real name — e.g. qa-service
    // stamps it on inspection sign-offs — without calling auth-service.
    public String generateToken(String username, String email, Set<String> roles, Long supplierId, String fullName) {
        return generateToken(username, email, roles, supplierId, fullName, null, "STANDARD", false);
    }

    // Full overload carrying Step 5A export-control clearance claims so downstream services
    // can enforce ITAR / EAR gates directly from the verified JWT without calling auth-service.
    public String generateToken(String username, String email, Set<String> roles, Long supplierId,
                                String fullName, String citizenshipCountry, String securityClearance,
                                Boolean itarAuthorized) {
        Map<String, Object> extraClaims = new HashMap<>();
        extraClaims.put("email", email);
        extraClaims.put("roles", roles);
        if (supplierId != null) extraClaims.put("supplierId", supplierId);
        if (fullName != null && !fullName.isBlank()) extraClaims.put("fullName", fullName);
        if (citizenshipCountry != null && !citizenshipCountry.isBlank()) {
            extraClaims.put("citizenshipCountry", citizenshipCountry.trim().toUpperCase());
        }
        extraClaims.put("securityClearance",
                securityClearance != null && !securityClearance.isBlank() ? securityClearance : "STANDARD");
        extraClaims.put("itarAuthorized", Boolean.TRUE.equals(itarAuthorized));
        return buildToken(extraClaims, username, jwtExpiration);
    }

    // Short-lived OPERATOR co-sign token for AS9100 dual sign-off. It is NOT a login token:
    // it carries no roles (so every service's @PreAuthorize rejects it as a bearer token),
    // a "purpose" claim that qa-service requires, and is bound to the QA user who requested
    // it and to the exact part + batch being released, so it can't be replayed elsewhere.
    public static final String OPERATOR_SIGNOFF_PURPOSE = "OPERATOR_SIGNOFF";

    public String generateOperatorSignOffToken(String operatorUsername, String fullName, String badgeNumber,
                                               String cosignFor, Long partId, String batchNumber,
                                               long ttlMs) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("purpose", OPERATOR_SIGNOFF_PURPOSE);
        claims.put("roles", java.util.List.of());
        claims.put("cosignFor", cosignFor);
        claims.put("partId", partId);
        claims.put("batchNumber", batchNumber);
        if (badgeNumber != null) claims.put("badgeNumber", badgeNumber);
        if (fullName != null && !fullName.isBlank()) claims.put("fullName", fullName);
        return buildToken(claims, operatorUsername, ttlMs);
    }

    public static final String RII_STAMP_PURPOSE = "RII_SECOND_STAMP";

    public String generateRiiSignOffToken(String inspectorUsername, String fullName, String badgeNumber,
                                          String requestedBy, Long orderId, Long stageLogId, long ttlMs) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("purpose", RII_STAMP_PURPOSE);
        claims.put("roles", java.util.List.of());
        claims.put("requestedBy", requestedBy);
        claims.put("orderId", orderId);
        claims.put("stageLogId", stageLogId);
        if (badgeNumber != null) claims.put("badgeNumber", badgeNumber);
        if (fullName != null && !fullName.isBlank()) claims.put("fullName", fullName);
        return buildToken(claims, inspectorUsername, ttlMs);
    }
    private String buildToken(Map<String, Object> extraClaims, String username, long expiration) {
        return Jwts.builder()
                .claims(extraClaims)
                .subject(username)
                .issuedAt(new Date(System.currentTimeMillis()))
                .expiration(new Date(System.currentTimeMillis() + expiration))
                .signWith(getSignInKey())
                .compact();
    }

    public boolean isTokenValid(String token, String username) {
        return extractUsername(token).equals(username) && !isTokenExpired(token);
    }

    public boolean isTokenExpired(String token) {
        return extractExpiration(token).before(new Date());
    }

    private Date extractExpiration(String token) {
        return extractClaim(token, Claims::getExpiration);
    }

    public Claims extractAllClaims(String token) {
        return Jwts.parser().verifyWith(getSignInKey()).build().parseSignedClaims(token).getPayload();
    }

    private SecretKey getSignInKey() {
        return Keys.hmacShaKeyFor(secretKey.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
}