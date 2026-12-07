package com.aerospace.qa_service.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Objects;

/**
 * Verifies the operator co-sign token issued by auth-service (/api/auth/cosign).
 * No call to auth-service is needed: the token is signed with the shared JWT secret,
 * so a valid signature proves auth-service checked the operator's own password.
 */
@Component
@RequiredArgsConstructor
public class OperatorSignOffVerifier {

    static final String PURPOSE = "OPERATOR_SIGNOFF";

    private final JwtUtil jwtUtil;

    public record VerifiedOperator(String username, String fullName, String badgeNumber) {}

    public VerifiedOperator verify(String token, String loggedInQaUser, Long partId, String batchNumber) {
        Claims claims;
        try {
            claims = jwtUtil.parseClaims(token);
        } catch (ExpiredJwtException e) {
            throw new IllegalArgumentException(
                    "Operator sign-off has expired (valid for 5 minutes). Please verify the operator again.");
        } catch (Exception e) {
            throw new IllegalArgumentException("Operator sign-off is invalid. Please verify the operator again.");
        }

        // A normal login token must not be accepted here — only a real co-sign token
        if (!PURPOSE.equals(claims.get("purpose"))) {
            throw new IllegalArgumentException("Operator sign-off is invalid. Please verify the operator again.");
        }
        // Must have been requested by THIS QA user's session...
        if (loggedInQaUser == null || !loggedInQaUser.equalsIgnoreCase((String) claims.get("cosignFor"))) {
            throw new IllegalArgumentException("Operator sign-off was issued to a different QA session.");
        }
        // ...for THIS exact part and batch (stops replaying one sign-off on another batch)
        Object tokenPart = claims.get("partId");
        Long tokenPartId = tokenPart instanceof Number n ? n.longValue() : null;
        if (!Objects.equals(tokenPartId, partId) || !Objects.equals(claims.get("batchNumber"), batchNumber)) {
            throw new IllegalArgumentException("Operator sign-off was given for a different batch. Please verify the operator again.");
        }
        return new VerifiedOperator(claims.getSubject(), (String) claims.get("fullName"),
                (String) claims.get("badgeNumber"));
    }
}
