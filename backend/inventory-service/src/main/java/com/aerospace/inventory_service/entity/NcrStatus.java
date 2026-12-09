package com.aerospace.inventory_service.entity;

public enum NcrStatus {
    OPEN,
    PENDING_MRB_APPROVAL, // USE_AS_IS / REWORK proposed by QA, waiting for the second MRB signer
    DISPOSITIONED
}