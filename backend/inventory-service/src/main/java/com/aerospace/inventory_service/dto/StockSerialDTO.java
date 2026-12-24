package com.aerospace.inventory_service.dto;

import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StockSerialDTO {
    private Long id;
    private Long partId;
    private String serialNumber;
    private String batchNumber;
    private String heatLotNumber;
    private String status;
    private String location;
    private String poNumber;
    private String grnNumber;
    private String sourceProductionOrderRef;
    private LocalDateTime manufacturedAt;
    private LocalDateTime expiryDate;
    private Long issueRecordId;
    private String issuedToOrderRef;
    private LocalDateTime issuedAt;
    private LocalDateTime createdAt;
    private BigDecimal tsnHours;
    private Integer csnCycles;
    private BigDecimal tsoHours;
    private Integer csoCycles;
    private LocalDateTime lastOverhauledAt;
    private String backToBirthRef;
    private String installedOnRef;
    private BigDecimal remainingHours;
    private Integer remainingCycles;
    private Long remainingDays;
    private boolean lifeExpired;
}