package com.aerospace.production_service.dto;

import lombok.*;
import java.math.BigDecimal;

@Data @Builder @NoArgsConstructor @AllArgsConstructor
public class RoutingOperationParameterDTO {
    private Long id;
    private Integer sequenceNo;
    private String paramName;
    private BigDecimal nominalValue;
    private BigDecimal tolerancePlus;
    private BigDecimal toleranceMinus;
    private String unit;
    private boolean critical;
}