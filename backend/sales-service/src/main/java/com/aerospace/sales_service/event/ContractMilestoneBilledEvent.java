package com.aerospace.sales_service.event;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

// Published after a contract milestone is billed; finance-service raises the AR invoice from it.
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ContractMilestoneBilledEvent {
    private String invoiceRef;      // sales CINV-... reference, reused as the finance AR invoice number
    private String contractNumber;
    private String programCode;
    private String milestoneCode;
    private String description;
    private Long customerId;
    private String customerName;
    private String customerCode;
    private BigDecimal amount;
    private String currency;
    private String billedBy;
}
