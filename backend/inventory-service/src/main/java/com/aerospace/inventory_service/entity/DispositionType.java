package com.aerospace.inventory_service.entity;

public enum DispositionType {
    RETURN_TO_VENDOR,
    SCRAP,
    USE_AS_IS,
    REWORK;

    // USE_AS_IS and REWORK are concessions: the part is NOT thrown away, so a Material
    // Review Board (two different people) must agree before any stock moves (AS9100 §8.7).
    public boolean requiresMrb() {
        return this == USE_AS_IS || this == REWORK;
    }
}
