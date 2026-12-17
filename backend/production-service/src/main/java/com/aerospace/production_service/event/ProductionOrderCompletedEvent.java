package com.aerospace.production_service.event;

import lombok.*;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProductionOrderCompletedEvent {
    private Long productionOrderId;
    private String poNumber;
    private String productName;
    private String productCode;
    private String aircraftType;
    private Integer plannedQuantity;
    private Integer producedQuantity;
    private Integer rejectedQuantity;
    private Boolean qualityPassed;
    private String qualityNotes;
    private String supervisorName;
    private String closureNotes;
    private String batchNumber;
    private Long outputPartId;        // FK into inventory-service's Part — required before completion
    private List<String> serialNumbers; // optional, only needed if the output part is serialized
    private String outputPartNumber;  // denormalized Part.skuCode, for display
    private String outputLocationCode; // Which warehouse Location to credit the stock at
}
