package com.aerospace.qa_service.entity;

// AS9102 Form 1, "Reason for Full/Partial FAI" (AS9102 section 4.4 triggers)
public enum FaiReason {
    NEW_PART,
    DESIGN_CHANGE,
    MANUFACTURING_SOURCE_CHANGE,   // new supplier or new plant
    PROCESS_CHANGE,                // tooling, NC program, special process
    PRODUCTION_LAPSE_2_YEARS,      // no production for 2+ years
    CUSTOMER_REQUEST
}