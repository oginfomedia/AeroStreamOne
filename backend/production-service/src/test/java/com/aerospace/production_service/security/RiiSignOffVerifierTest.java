package com.aerospace.production_service.security;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

// Module 3 / Step 3B — RII independent second stamp. Tokens are built exactly the way
// auth-service JwtTokenService.generateRiiSignOffToken builds them.
class RiiSignOffVerifierTest {

    private static final String SECRET = "404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970";
    private RiiSignOffVerifier verifier;

    @BeforeEach
    void setUp() {
        JwtUtil jwtUtil = new JwtUtil();
        ReflectionTestUtils.setField(jwtUtil, "jwtSecret", SECRET);
        verifier = new RiiSignOffVerifier(jwtUtil);
    }

    private String token(String secret, String purpose, String subject, String requestedBy,
                         Object orderId, Object stageId, long ttlMs) {
        Map<String, Object> claims = new HashMap<>();
        if (purpose != null) claims.put("purpose", purpose);
        claims.put("roles", List.of());
        claims.put("requestedBy", requestedBy);
        claims.put("orderId", orderId);
        claims.put("stageLogId", stageId);
        claims.put("badgeNumber", "QA-77");
        claims.put("fullName", "Priya Inspector");
        return Jwts.builder().claims(claims).subject(subject)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + ttlMs))
                .signWith(Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8)))
                .compact();
    }

    private String ok() {
        return token(SECRET, "RII_SECOND_STAMP", "priya.qa", "ravi.op", 10L, 55L, 60_000);
    }

    @Test
    void validToken_returnsInspector() {
        var v = verifier.verify(ok(), "RAVI.OP", 10L, 55L);
        assertEquals("priya.qa", v.username());
        assertEquals("QA-77", v.badgeNumber());
        assertEquals("Priya Inspector", v.fullName());
    }

    @Test
    void missingToken_rejected() {
        assertThrows(IllegalArgumentException.class, () -> verifier.verify(null, "ravi.op", 10L, 55L));
        assertThrows(IllegalArgumentException.class, () -> verifier.verify("  ", "ravi.op", 10L, 55L));
    }

    @Test
    void expiredToken_rejectedWithExpiryMessage() {
        String t = token(SECRET, "RII_SECOND_STAMP", "priya.qa", "ravi.op", 10L, 55L, -1_000);
        var ex = assertThrows(IllegalArgumentException.class, () -> verifier.verify(t, "ravi.op", 10L, 55L));
        assertTrue(ex.getMessage().contains("expired"));
    }

    @Test
    void tokenSignedWithOtherSecret_rejected() {
        String t = token("A_COMPLETELY_DIFFERENT_SECRET_THAT_IS_LONG_ENOUGH_FOR_HS256!!", "RII_SECOND_STAMP",
                "priya.qa", "ravi.op", 10L, 55L, 60_000);
        var ex = assertThrows(IllegalArgumentException.class, () -> verifier.verify(t, "ravi.op", 10L, 55L));
        assertTrue(ex.getMessage().contains("invalid"));
    }

    @Test
    void operatorCosignToken_cannotBeReusedAsRiiStamp() {
        String t = token(SECRET, "OPERATOR_SIGNOFF", "priya.qa", "ravi.op", 10L, 55L, 60_000);
        assertThrows(IllegalArgumentException.class, () -> verifier.verify(t, "ravi.op", 10L, 55L));
    }

    @Test
    void normalLoginToken_withoutPurpose_rejected() {
        String t = token(SECRET, null, "priya.qa", "ravi.op", 10L, 55L, 60_000);
        assertThrows(IllegalArgumentException.class, () -> verifier.verify(t, "ravi.op", 10L, 55L));
    }

    @Test
    void tokenIssuedToAnotherSession_rejected() {
        var ex = assertThrows(IllegalArgumentException.class, () -> verifier.verify(ok(), "someone.else", 10L, 55L));
        assertTrue(ex.getMessage().contains("different user"));
    }

    @Test
    void tokenForOtherStage_rejected() {
        assertThrows(IllegalArgumentException.class, () -> verifier.verify(ok(), "ravi.op", 10L, 56L));
    }

    @Test
    void tokenForOtherOrder_rejected() {
        assertThrows(IllegalArgumentException.class, () -> verifier.verify(ok(), "ravi.op", 11L, 55L));
    }

    @Test
    void selfStamp_rejected_caseInsensitive() {
        String t = token(SECRET, "RII_SECOND_STAMP", "Ravi.Op", "ravi.op", 10L, 55L, 60_000);
        var ex = assertThrows(IllegalArgumentException.class, () -> verifier.verify(t, "ravi.op", 10L, 55L));
        assertTrue(ex.getMessage().contains("DIFFERENT"));
    }

    @Test
    void nullCurrentUser_rejected() {
        assertThrows(IllegalArgumentException.class, () -> verifier.verify(ok(), null, 10L, 55L));
    }

    @Test
    void ids_serializedAsInt_stillMatch() {
        // JJWT deserializes small numbers as Integer — verify the Number->long normalisation works
        String t = token(SECRET, "RII_SECOND_STAMP", "priya.qa", "ravi.op", 10, 55, 60_000);
        assertEquals("priya.qa", verifier.verify(t, "ravi.op", 10L, 55L).username());
    }

    @Test
    void ids_asStrings_rejected() {
        String t = token(SECRET, "RII_SECOND_STAMP", "priya.qa", "ravi.op", "10", "55", 60_000);
        assertThrows(IllegalArgumentException.class, () -> verifier.verify(t, "ravi.op", 10L, 55L));
    }
}
