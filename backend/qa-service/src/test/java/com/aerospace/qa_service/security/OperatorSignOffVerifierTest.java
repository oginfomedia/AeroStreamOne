package com.aerospace.qa_service.security;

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

// Builds tokens exactly like auth-service's JwtTokenService does, with the shared secret
class OperatorSignOffVerifierTest {

    private static final String SECRET = "404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970";
    private OperatorSignOffVerifier verifier;

    @BeforeEach
    void setUp() {
        JwtUtil jwtUtil = new JwtUtil();
        ReflectionTestUtils.setField(jwtUtil, "jwtSecret", SECRET);
        verifier = new OperatorSignOffVerifier(jwtUtil);
    }

    private String token(String purpose, String cosignFor, long partId, String batch, long ttlMs) {
        Map<String, Object> claims = new HashMap<>();
        if (purpose != null) claims.put("purpose", purpose);
        claims.put("roles", List.of());
        claims.put("cosignFor", cosignFor);
        claims.put("partId", partId);
        claims.put("batchNumber", batch);
        claims.put("badgeNumber", "OP-104");
        claims.put("fullName", "Rahul Patil");
        return Jwts.builder().claims(claims).subject("rahul.op")
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + ttlMs))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();
    }

    @Test
    void validToken_returnsOperator() {
        var op = verifier.verify(token("OPERATOR_SIGNOFF", "sneha.qa", 1, "B-1", 60_000), "Sneha.QA", 1L, "B-1");
        assertEquals("rahul.op", op.username());
        assertEquals("OP-104", op.badgeNumber());
        assertEquals("Rahul Patil", op.fullName());
    }

    @Test
    void expiredToken_rejected() {
        var ex = assertThrows(IllegalArgumentException.class,
                () -> verifier.verify(token("OPERATOR_SIGNOFF", "sneha.qa", 1, "B-1", -1_000), "sneha.qa", 1L, "B-1"));
        assertTrue(ex.getMessage().contains("expired"));
    }

    @Test
    void normalLoginToken_rejected() {
        assertThrows(IllegalArgumentException.class,
                () -> verifier.verify(token(null, "sneha.qa", 1, "B-1", 60_000), "sneha.qa", 1L, "B-1"));
    }

    @Test
    void tokenForAnotherBatch_rejected() {
        var ex = assertThrows(IllegalArgumentException.class,
                () -> verifier.verify(token("OPERATOR_SIGNOFF", "sneha.qa", 1, "B-1", 60_000), "sneha.qa", 1L, "B-2"));
        assertTrue(ex.getMessage().contains("different batch"));
    }

    @Test
    void tokenIssuedToAnotherQaSession_rejected() {
        assertThrows(IllegalArgumentException.class,
                () -> verifier.verify(token("OPERATOR_SIGNOFF", "other.qa", 1, "B-1", 60_000), "sneha.qa", 1L, "B-1"));
    }

    @Test
    void tamperedToken_rejected() {
        String t = token("OPERATOR_SIGNOFF", "sneha.qa", 1, "B-1", 60_000);
        assertThrows(IllegalArgumentException.class,
                () -> verifier.verify(t.substring(0, t.length() - 3) + "abc", "sneha.qa", 1L, "B-1"));
    }
}
