package com.aerospace.production_service.dto;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

// As-built record / Digital Traveler (eDHR) for one production order — or for one
// serial number, in which case serializedUnits holds just that unit. Everything a
// serial traces back to: raw-material lots (batch + stores issue no.) and every
// routing operation (who did it, on which machine, with which calibrated tool).
@Data
@Builder
public class AsBuiltGenealogyDTO {
    private Long productionOrderId;
    private String poNumber;
    private String woNumber;
    private String productName;
    private String productCode;
    private Long outputPartId;
    private String outputPartNumber;
    private String outputBatchNumber;
    private Integer plannedQuantity;
    private Integer producedQuantity;
    private Integer rejectedQuantity;
    private String qualityStandard;
    private Boolean qualityPassed;
    private String status;
    private LocalDateTime startedAt;
    private LocalDateTime completedAt;
    private List<SerializedUnitItem> serializedUnits;
    private List<ConsumedMaterialItem> consumedMaterials;
    private List<GenealogyLinkItem> genealogyLinks;
    private List<OperationTraceItem> operations;

    @Data
    @Builder
    public static class SerializedUnitItem {
        private Long id;
        private String serialNumber;
        private String status;
        private String builtBy;
        private LocalDateTime builtAt;
    }

    @Data
    @Builder
    public static class ConsumedMaterialItem {
        private Long materialId;
        private Long partId;
        private String partName;
        private String partNumber;
        private String batchNumber;
        private String materialIssueNumber;
        private String serialNumbers;
        private String heatLotNumber;
        private Integer quantityRequired;
        private Integer quantityConsumed;
        private Integer quantityWasted;
    }

    @Data
    @Builder
    public static class GenealogyLinkItem {
        private Long id;
        private String parentSerialNumber;
        private Long childMaterialId;
        private Long childPartId;
        private String childPartNumber;
        private String childPartName;
        private String childSerialNumber;
        private String childBatchNumber;
        private String heatLotNumber;
        private String materialIssueNumber;
        private Integer quantityUsed;
        private String linkedBy;
        private LocalDateTime linkedAt;
    }

    @Data
    @Builder
    public static class OperationTraceItem {
        private Long stageId;
        private Long materialId;
        private String materialPartNumber; // which BOM line this operation belongs to (null = order-level)
        private Integer sequenceNumber;
        private Integer attemptNumber;
        private String stageName;
        private String operationType;
        private String status;
        private Integer quantityIn;
        private Integer quantityOut;
        private Integer scrapCount;
        private Long machineId;
        private Long employeeId;
        private Long toolingId;
        private String calibratedToolTag;
        private String operatorName;
        private String operatorUsername;
        private LocalDateTime startedAt;
        private LocalDateTime completedAt;
        private String remarks;
        private String drawingNumber;
        private String cncProgramRef;
        private String cncProgramRevision;
        private String specialProcessType;
        private String acceptanceSpec;
        private String runBatchRef;
        private BigDecimal temperatureC;
        private BigDecimal pressureBar;
        private Integer soakDurationMinutes;
        private String ndtMethod;
        private String witnessCouponRef;
        private String witnessCouponResult;
        private String nadcapCertSnapshot;
        private Boolean riiRequired;
        private String riiInspectorUsername;
        private String riiInspectorFullName;
        private String riiInspectorBadge;
        private LocalDateTime riiStampedAt;
        private String riiRemarks;
        private List<StageMeasurementResponseDTO> measurements;
    }
}
