package com.aerospace.inventory_service.dto;

import lombok.Data;

// Who is signing is NOT part of this request any more: it is taken from the JWT
// in NcrController. Anything like "dispositionedBy" that a browser sends is ignored.
@Data
public class DispositionRequest {
    private String dispositionType;       // RETURN_TO_VENDOR | SCRAP | USE_AS_IS | REWORK
    private String remarks;
    private String customerConcessionRef; // customer's concession / waiver number; required for USE_AS_IS
}