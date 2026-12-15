package com.aerospace.procurement_service.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

// Minimal open-PO summary for cross-service lookups (inventory's ECN impact analysis):
// exposes only the PO number and status, not prices or supplier terms.
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OpenPoForSkuDTO {
    private String poNumber;
    private String status;
}
