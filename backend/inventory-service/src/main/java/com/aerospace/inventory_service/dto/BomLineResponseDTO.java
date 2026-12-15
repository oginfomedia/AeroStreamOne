package com.aerospace.inventory_service.dto;

import lombok.*;
import java.math.BigDecimal;

@Data @Builder @NoArgsConstructor @AllArgsConstructor
public class BomLineResponseDTO {
    private Long id;
    private Integer lineNumber;
    private Long componentPartId;
    private String componentSkuCode;
    private String componentName;
    private String componentRevision;
    private String procurementType;
    private BigDecimal quantityPer;
    private String uom;
    private BigDecimal scrapFactorPercent;
    private BigDecimal yieldPercent;
    private boolean phantom;
    private String referenceDesignator;
    private String notes;
}