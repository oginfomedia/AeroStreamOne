package com.aerospace.inventory_service.dto;

import lombok.*;
import java.util.List;

@Data @Builder @NoArgsConstructor @AllArgsConstructor
public class EcnImpactSummaryDTO {
    private Long partId;
    private String skuCode;
    private int approvedStockQty;
    private int pendingQaStockQty;
    private int reservedStockQty;
    private List<String> whereUsedParentParts;
    private List<String> activeProductionOrders;
    private List<String> affectedRoutingTemplates;
    private List<String> openPurchaseOrders;
    private List<String> warnings; // notes when a downstream service was unreachable or refused the lookup
}