package com.aerospace.production_service.dto;

import lombok.*;

// One open (not COMPLETED / CANCELLED) production order that has the part on any of its
// BOM lines, whatever the line's issue status — used by inventory's ECN impact analysis.
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ActiveOrderUsingPartResponse {
    private Long productionOrderId;
    private String poNumber;
    private String status;
    private String woNumber;
}
