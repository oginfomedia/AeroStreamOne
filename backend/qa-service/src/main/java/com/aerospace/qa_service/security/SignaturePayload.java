package com.aerospace.qa_service.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

// Canonical, tamper-evident payload for record signatures (FAI, CoC).
// Each field is written as  key=len:value;  — the length prefix means no value can
// fake a field boundary ("a|b" tricks), and null is written as  key=-1;  so null != "".
// The same fields in the same order always give the same SHA-256 hex digest.
public final class SignaturePayload {

    private final StringBuilder sb = new StringBuilder(512);

    public SignaturePayload put(String key, Object value) {
        sb.append(key).append('=');
        if (value == null) {
            sb.append("-1;");
            return this;
        }
        String s = value.toString();
        sb.append(s.length()).append(':').append(s).append(';');
        return this;
    }

    public String sha256Hex() {
        return sha256Hex(sb.toString());
    }

    @Override
    public String toString() {
        return sb.toString();
    }

    public static String sha256Hex(String payload) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    // Constant-time comparison: the time taken doesn't reveal how many leading chars matched.
    public static boolean matches(String expectedHex, String storedHex) {
        if (expectedHex == null || storedHex == null) return false;
        return MessageDigest.isEqual(expectedHex.getBytes(StandardCharsets.UTF_8),
                                     storedHex.getBytes(StandardCharsets.UTF_8));
    }
}
