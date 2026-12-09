package com.aerospace.qa_service.dto;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
public class OutOfToleranceImpactDTO {
    private Long equipmentId;
    private String assetTag;
    private String equipmentName;
    private String equipmentStatus;

    private Long failedCalibrationId;
    private LocalDateTime failedCalibratedAt;
    private String failedPerformedBy;
    private String failedRemarks;

    // Last PASS or ADJUSTED calibration before the failure (null = never passed before)
    private LocalDateTime windowStart;

    private List<ImpactedInspection> impactedInspections;
    private List<ImpactedFai> impactedFais;

    @Data
    @Builder
    public static class ImpactedInspection {
        private Long id;
        private Long partId;
        private String batchNumber;
        private String decision;
        private Integer approvedQty;
        private Integer rejectedQty;
        private String inspectorName;
        private String inspectorUsername;
        private LocalDateTime inspectedAt;
    }

    @Data
    @Builder
    public static class ImpactedFai {
        private Long id;
        private String faiNumber;
        private Long partId;
        private String partName;
        private String skuCode;
        private String batchNumber;
        private String overallResult;
        private String inspectorName;
        private String inspectorUsername;
        private LocalDateTime performedAt;
    }
}