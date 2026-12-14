package com.aerospace.inventory_service.entity;

import java.util.Locale;

// Make-or-buy classification of an item (item master). Decides whether the item may be
// purchased at all: a Purchase Requisition / Purchase Order line, and any auto-raised
// shortage or low-stock PR, is only allowed for BUY and MAKE_OR_BUY items.
public enum ProcurementType {
    BUY,          // always bought from a supplier (raw material, consumables, bought-out parts)
    MAKE,         // always made in-house through a Production Order (finished goods, sub-assemblies)
    MAKE_OR_BUY;  // either — e.g. a spare we normally build but can also subcontract

    public boolean isPurchasable() {
        return this != MAKE;
    }

    // Null/blank -> BUY (the default for every item that existed before this field).
    public static ProcurementType parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return BUY;
        }
        try {
            return valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException(
                    "Unknown procurement type '" + raw + "' — use BUY, MAKE or MAKE_OR_BUY.");
        }
    }
}
