package com.aerospace.qa_service.dto;

import lombok.Builder;
import lombok.Data;
import java.time.LocalDateTime;

// What the API sends back after saving an inspection
@Data
@Builder
public class InspectionResponseDTO {
    private Long id;
    private Long partId;
    private String batchNumber;
    private String decision;           // APPROVED, REJECTED, or PARTIALLY_APPROVED
    private Integer approvedQty;
    private Integer rejectedQty;
    private String criteria;
    private String remarks;
    private String certificateNumber;
    private String equipmentAssetTag;
    private String inspectorName;
    private String inspectorUsername;
    private String operatorName;
    private String operatorUsername;
    private String operatorStampCode;
    private LocalDateTime operatorSignedAt;
    private String qaBadgeNumber;
    private LocalDateTime qaSignedAt;
    private LocalDateTime inspectedAt;
    private boolean publishedToInventory;  // true once Kafka message sent successfully
}