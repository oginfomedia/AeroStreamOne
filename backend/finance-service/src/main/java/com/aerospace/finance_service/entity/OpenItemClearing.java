package com.aerospace.finance_service.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "open_item_clearings")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class OpenItemClearing {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(length = 50)
    private String tenantId;

    @Column(name = "clearing_number", nullable = false, unique = true, length = 30)
    private String clearingNumber;

    // AR | AP
    @Column(name = "ledger_type", nullable = false, length = 10)
    private String ledgerType;

    @Column(name = "counterparty_ref", nullable = false, length = 60)
    private String counterpartyRef;

    @Column(name = "counterparty_name", length = 200)
    private String counterpartyName;

    @Column(name = "invoice_ref", nullable = false, length = 60)
    private String invoiceRef;

    @Column(name = "settlement_ref", nullable = false, length = 60)
    private String settlementRef;

    // CASH_RECEIPT | CREDIT_MEMO | SUPPLIER_PAYMENT | DEBIT_NOTE
    @Column(name = "settlement_type", nullable = false, length = 30)
    private String settlementType;

    @Column(name = "cleared_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal clearedAmount;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "cleared_date", nullable = false)
    private LocalDate clearedDate;

    @Column(length = 500)
    private String remarks;

    @Column(name = "cleared_by", nullable = false, length = 100)
    private String clearedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = LocalDateTime.now();
        if (clearedDate == null) clearedDate = LocalDate.now();
    }
}
