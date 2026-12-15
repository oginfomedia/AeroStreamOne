package com.aerospace.production_service.dto;

import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data @Builder @NoArgsConstructor @AllArgsConstructor
public class StageMeasurementResponseDTO {
    private Long id;
    private Integer sequenceNo;
    private String paramName;
    private BigDecimal nominalValue;
    private BigDecimal tolerancePlus;
    private BigDecimal toleranceMinus;
    private String unit;
    private boolean critical;
    private BigDecimal actualValue;
    private Boolean inTolerance;
    private String gaugeAssetTag;
    private String measuredBy;
    private LocalDateTime measuredAt;
}