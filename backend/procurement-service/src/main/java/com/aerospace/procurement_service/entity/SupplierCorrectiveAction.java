package com.aerospace.procurement_service.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

// SCAR — raised automatically when incoming QA rejects material from a supplier's PO
// (see ScarServiceImpl.createAutoScarIfNeeded). The supplier answers on the portal with
// root cause + corrective/preventive action; QA verifies and closes (or rejects back).
@Entity
@Table(name = "supplier_corrective_actions")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SupplierCorrectiveAction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 100)
    private String scarNumber; // e.g. SCAR-2026-000001

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "supplier_id", nullable = false)
    @ToString.Exclude
    private Supplier supplier;

    @Column(nullable = false, length = 100)
    private String poNumber;

    @Column(nullable = false, length = 100)
    private String skuCode;

    @Column(length = 100)
    private String batchNumber;

    @Column(nullable = false, length = 100)
    private String ncrNumber;

    @Column(nullable = false)
    private Integer rejectedQuantity;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    @Builder.Default
    private ScarStatus status = ScarStatus.OPEN;

    @Column(length = 1000)
    private String issueSummary;

    private LocalDate dueDate;

    @Column(length = 2000)
    private String rootCause;

    @Column(length = 2000)
    private String correctiveAction;

    @Column(length = 2000)
    private String preventiveAction;

    private String respondedBy;
    private LocalDateTime respondedAt;

    @Column(length = 1000)
    private String verificationRemarks;

    private String closedBy;
    private LocalDateTime closedAt;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        if (this.createdAt == null) this.createdAt = LocalDateTime.now();
        if (this.dueDate == null) this.dueDate = LocalDate.now().plusDays(14);
    }
}
