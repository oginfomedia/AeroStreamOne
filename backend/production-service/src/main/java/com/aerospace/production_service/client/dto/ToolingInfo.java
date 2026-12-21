package com.aerospace.production_service.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

import java.math.BigDecimal;

// Local mirror of production-resource-service's ToolingResponseDTO — only the
// fields production-service actually needs to validate a stage assignment or amortise cost.
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class ToolingInfo {
    private Long id;
    private String toolCode;
    private String status;
    private String occupancy;
    private Integer maxShotLimit;
    private Integer currentShotCount;
    private Integer wearPercent;
    private BigDecimal purchaseCost;
    private BigDecimal amortizationPerUnit;
}
