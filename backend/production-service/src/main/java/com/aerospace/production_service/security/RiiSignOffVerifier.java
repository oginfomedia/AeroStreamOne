package com.aerospace.production_service.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Objects;

/**
 * Verifies the short-lived RII second-stamp token issued by auth-service (/api/auth/rii-cosign)
 * using the shared JWT secret (no extra HTTP round-trip needed on stage submit).
 */
@Component
@RequiredArgsConstructor
public class RiiSignOffVerifier {

    static final String PURPOSE = "RII_SECOND_STAMP";

    private final JwtUtil jwtUtil;

    public record VerifiedRiiInspector(String username, String fullName, String badgeNumber) {}

    public VerifiedRiiInspector verify(String token, String currentUser, Long orderId, Long stageLogId) {
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException(
                    "RII Required: verify the independent second inspector (password or badge) before completing this operation.");
        }
        Claims claims;
        try {
            claims = jwtUtil.parseClaims(token);
        } catch (ExpiredJwtException e) {
            throw new IllegalArgumentException(
                    "RII second stamp has expired (valid for 5 minutes). Please verify the RII inspector again.");
        } catch (Exception e) {
            throw new IllegalArgumentException("RII second-stamp token is invalid. Please verify the RII inspector again.");
        }

        if (!PURPOSE.equals(claims.get("purpose"))) {
            throw new IllegalArgumentException("Invalid token purpose for RII sign-off.");
        }
        if (currentUser == null || !currentUser.equalsIgnoreCase((String) claims.get("requestedBy"))) {
            throw new IllegalArgumentException("RII sign-off was issued to a different user session.");
        }
        Object tokenOrder = claims.get("orderId");
        Object tokenStage = claims.get("stageLogId");
        Long tokOrderId = tokenOrder instanceof Number n ? n.longValue() : null;
        Long tokStageId = tokenStage instanceof Number n ? n.longValue() : null;
        if (!Objects.equals(tokOrderId, orderId) || !Objects.equals(tokStageId, stageLogId)) {
            throw new IllegalArgumentException("RII sign-off was issued for a different operation/stage. Please verify again.");
        }

        String riiUser = claims.getSubject();
        if (riiUser == null || riiUser.equalsIgnoreCase(currentUser)) {
            throw new IllegalArgumentException(
                    "RII Separation of Duties: the independent second stamp must be performed by a DIFFERENT person.");
        }
        return new VerifiedRiiInspector(
                riiUser,
                (String) claims.get("fullName"),
                (String) claims.get("badgeNumber"));
    }
}