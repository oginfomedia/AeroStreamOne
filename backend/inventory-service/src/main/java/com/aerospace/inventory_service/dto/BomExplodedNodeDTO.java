package com.aerospace.inventory_service.dto;

import lombok.*;
import java.math.BigDecimal;
import java.util.List;

@Data @Builder @NoArgsConstructor @AllArgsConstructor
public class BomExplodedNodeDTO {
    private int level;                 // 1, 2, 3... (Indented level)
    private Long partId;
    private String skuCode;
    private String partName;
    private String revision;
    private String procurementType;
    private String uom;
    private BigDecimal quantityPer;
    private BigDecimal scrapFactorPercent;
    private BigDecimal yieldPercent;
    private BigDecimal extendedQuantity; // qty including scrap and yield
    private boolean phantom;
    private String referenceDesignator;
    private List<PartAlternateResponseDTO> alternates;
    private List<BomExplodedNodeDTO> children;
}