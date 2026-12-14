package com.aerospace.finance_service.event;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

// Local mirror of procurement-service's DebitNoteRaisedEvent (topic debit-note-raised).
@Data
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
