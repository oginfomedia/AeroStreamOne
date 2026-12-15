package com.aerospace.inventory_service.service.impl;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PartSerialEffectivityTest {

    @Test
    void numericSuffix_comparedAsNumber() {
        assertTrue(PartServiceImpl.compareSerials("SN-9", "SN-10") < 0);
        assertTrue(PartServiceImpl.compareSerials("SN-010", "SN-9") > 0);
        assertEquals(0, PartServiceImpl.compareSerials("sn-5", "SN-005"));
    }

    @Test
    void reversedRange_isRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> PartServiceImpl.validateSerialEffectivity("SN-999", "SN-001"));
    }

    @Test
    void validOrOpenEndedRanges_areAccepted() {
        assertDoesNotThrow(() -> PartServiceImpl.validateSerialEffectivity("SN-001", "SN-999"));
        assertDoesNotThrow(() -> PartServiceImpl.validateSerialEffectivity("SN-001", null));
        assertDoesNotThrow(() -> PartServiceImpl.validateSerialEffectivity(null, "SN-999"));
    }
}
