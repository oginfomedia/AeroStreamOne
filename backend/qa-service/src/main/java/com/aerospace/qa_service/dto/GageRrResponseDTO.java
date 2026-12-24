package com.aerospace.qa_service.dto;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@Builder
public class GageRrResponseDTO {
    private Long id;
    private Long equipmentId;
    private String assetTag;
    private LocalDateTime studyDate;
    private String conductedBy;
    private String partCharacteristic;
    private BigDecimal toleranceWidth;
    private Integer numOperators;
    private Integer numParts;
    private Integer numTrials;
    private BigDecimal repeatabilityEv;
    private BigDecimal reproducibilityAv;
    private BigDecimal partVariationPv;
    private BigDecimal grrCombined;
    private BigDecimal grrPercentTolerance;
    private Integer ndc;
    private String status;
    private String remarks;
    private LocalDateTime createdAt;
}
