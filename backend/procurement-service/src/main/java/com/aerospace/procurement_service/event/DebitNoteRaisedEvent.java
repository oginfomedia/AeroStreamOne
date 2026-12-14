package com.aerospace.procurement_service.event;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

// Published when a debit note is raised against a supplier (return-to-vendor after an NCR).
// finance-service posts it against Accounts Payable so the AP ledger nets the credit.
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DebitNoteRaisedEvent {
    private String debitNoteNumber;
    private Long supplierId;
    private String poNumber;
    private String ncrNumber;
    private BigDecimal amount;
    private String currency;
}
