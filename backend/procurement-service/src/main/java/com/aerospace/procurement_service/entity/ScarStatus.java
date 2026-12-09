package com.aerospace.procurement_service.entity;

// OPEN → (supplier responds) SUPPLIER_RESPONDED → (QA verifies) CLOSED,
// or → REJECTED (response not accepted; supplier must respond again).
public enum ScarStatus {
    OPEN,
    SUPPLIER_RESPONDED,
    CLOSED,
    REJECTED
}
