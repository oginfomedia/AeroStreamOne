package com.aerospace.qa_service.security;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

// Locks the canonical encoding. If this format ever changes, every stored v2 FAI/CoC
// signature stops verifying — so a change here must come with a new signature version.
class SignaturePayloadTest {

    @Test
    void encodingFormat_isStable() {
        String s = new SignaturePayload().put("a", "x|y").put("n", null).put("e", "").put("q", 40).toString();
        assertEquals("a=3:x|y;n=-1;e=0:;q=2:40;", s);
    }

    @Test
    void separatorInsideValue_cannotFakeAFieldBoundary() {
        String joined = new SignaturePayload().put("a", "x;b=1:y").sha256Hex();
        String split = new SignaturePayload().put("a", "x").put("b", "y").sha256Hex();
        assertNotEquals(joined, split);
    }

    @Test
    void matches_constantTimeAndNullSafe() {
        String h = new SignaturePayload().put("a", "1").sha256Hex();
        assertTrue(SignaturePayload.matches(h, h));
        assertFalse(SignaturePayload.matches(h, h.replace(h.charAt(0), h.charAt(0) == 'a' ? 'b' : 'a')));
        assertFalse(SignaturePayload.matches(h, null));
    }
}
