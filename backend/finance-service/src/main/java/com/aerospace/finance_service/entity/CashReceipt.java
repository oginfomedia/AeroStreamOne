package com.aerospace.finance_service.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "cash_receipts")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class CashReceipt {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(length = 50)
    private String tenantId;

    @Column(name = "receipt_number", nullable = false, unique = true, length = 30)
    private String receiptNumber;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "customer_id", nullable = false)
    private CustomerReference customer;

    @Column(name = "customer_name", length = 200)
    private String customerName;

    @Column(name = "invoice_number", length = 50)
    private String invoiceNumber;

    @Column(name = "receipt_date", nullable = false)
    private LocalDate receiptDate;

    @Column(nullable = false, precision = 18, scale = 2)
    private BigDecimal amount;

    @Column(name = "unallocated_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal unallocatedAmount;

    @Builder.Default
    @Column(nullable = false, length = 3)
    private String currency = "INR";

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_method", nullable = false, length = 20)
    private SupplierPayment.PaymentMethod paymentMethod;

    @Column(name = "reference_no", length = 100)
    private String referenceNo;

    // POSTED | CANCELLED
    @Builder.Default
    @Column(nullable = false, length = 20)
    private String status = "POSTED";

    @Column(name = "journal_entry_ref", length = 30)
    private String journalEntryRef;

    @Column(length = 500)
    private String remarks;

    @Column(name = "created_by", nullable = false, length = 100)
    private String createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = LocalDateTime.now();
        if (status == null || status.isBlank()) status = "POSTED";
        if (unallocatedAmount == null) unallocatedAmount = amount;
        if (currency == null || currency.isBlank()) currency = "INR";
    }
}
