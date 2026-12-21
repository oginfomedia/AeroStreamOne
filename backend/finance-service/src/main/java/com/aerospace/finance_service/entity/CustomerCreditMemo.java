package com.aerospace.finance_service.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "customer_credit_memos")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class CustomerCreditMemo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(length = 50)
    private String tenantId;

    @Column(name = "credit_memo_number", nullable = false, unique = true, length = 40)
    private String creditMemoNumber;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "customer_id", nullable = false)
    private CustomerReference customer;

    @Column(name = "customer_name", length = 200)
    private String customerName;

    @Column(name = "invoice_number", length = 50)
    private String invoiceNumber;

    @Column(name = "rma_number", length = 50)
    private String rmaNumber;

    @Column(name = "order_number", length = 50)
    private String orderNumber;

    @Column(name = "memo_date", nullable = false)
    private LocalDate memoDate;

    @Column(nullable = false, precision = 18, scale = 2)
    private BigDecimal amount;

    @Column(name = "remaining_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal remainingAmount;

    @Builder.Default
    @Column(nullable = false, length = 3)
    private String currency = "INR";

    @Column(length = 500)
    private String reason;

    // POSTED | APPLIED | CANCELLED
    @Builder.Default
    @Column(nullable = false, length = 20)
    private String status = "POSTED";

    @Column(name = "journal_entry_ref", length = 30)
    private String journalEntryRef;

    @Column(name = "created_by", nullable = false, length = 100)
    private String createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = LocalDateTime.now();
        if (status == null || status.isBlank()) status = "POSTED";
        if (remainingAmount == null) remainingAmount = amount;
        if (currency == null || currency.isBlank()) currency = "INR";
    }
}
