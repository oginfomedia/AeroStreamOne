package com.aerospace.inventory_service.dto;

import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ComponentHistoryCardDTO {
    private Long serialId;
    private Long partId;
    private String skuCode;
    private String partName;
    private String partRevision;
    private String serialNumber;
    private String batchNumber;
    private String heatLotNumber;
    private String poNumber;
    private String grnNumber;
    private String sourceProductionOrderRef;
    private String status;
    private String location;

    private boolean lifeLimited;
    private BigDecimal lifeLimitHours;
    private Integer lifeLimitCycles;
    private Integer lifeLimitDays;

    private BigDecimal tsnHours;
    private Integer csnCycles;
    private BigDecimal tsoHours;
    private Integer csoCycles;
    private BigDecimal remainingHours;
    private Integer remainingCycles;
    private Long remainingDays;
    private boolean lifeExpired;

    private LocalDateTime manufacturedAt;
    private LocalDateTime lastOverhauledAt;
    private String backToBirthRef;
    private String installedOnRef;
    private String issuedToOrderRef;
    private LocalDateTime issuedAt;
    private List<LlpUsageLogDTO> logs;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class LlpUsageLogDTO {
        private Long id;
        private String eventType;
        private BigDecimal hoursDelta;
        private Integer cyclesDelta;
        private BigDecimal tsnAfter;
        private Integer csnAfter;
        private BigDecimal tsoAfter;
        private Integer csoAfter;
        private String referenceDoc;
        private String remarks;
        private String recordedBy;
        private LocalDateTime recordedAt;
    }
}