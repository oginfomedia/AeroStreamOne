package com.aerospace.production_resource_service.dto;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@Builder
public class ToolingResponseDTO {
    private Long id;
    private String toolCode;
    private String name;
    private String toolingType;
    private String location;
    private String status;
    private String occupancy;
    private Long currentStageLogId;
    private Integer maxShotLimit;
    private Integer currentShotCount;
    private Integer totalCumulativeShots;
    private Integer regrindCount;
    private Integer maxRegrindLimit;
    private Integer wearPercent;
    private BigDecimal purchaseCost;
    private Integer amortizationUnits;
    private BigDecimal amortizationPerUnit;
    private Long version;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
