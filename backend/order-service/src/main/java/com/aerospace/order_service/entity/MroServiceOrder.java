package com.aerospace.order_service.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "mro_service_orders")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MroServiceOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "service_number", nullable = false, unique = true, length = 40)
    private String serviceNumber;

    // CORE_EXCHANGE | REPAIR_AND_RETURN | WARRANTY_CLAIM
    @Column(name = "order_category", nullable = false, length = 30)
    private String orderCategory;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "aircraft_id")
    @ToString.Exclude
    private MroAircraft aircraft;

    @Column(name = "customer_or_vendor", nullable = false, length = 200)
    private String customerOrVendor;

    @Column(name = "part_number", nullable = false, length = 100)
    private String partNumber;

    @Column(name = "part_name", nullable = false, length = 200)
    private String partName;

    @Column(name = "removed_serial_number", length = 100)
    private String removedSerialNumber;

    @Column(name = "replacement_serial_number", length = 100)
    private String replacementSerialNumber;

    @Builder.Default
    @Column(name = "core_deposit_amount", precision = 14, scale = 2)
    private BigDecimal coreDepositAmount = BigDecimal.ZERO;

    @Column(name = "core_due_date")
    private LocalDate coreDueDate;

    @Column(name = "core_returned_at")
    private LocalDate coreReturnedAt;

    @Builder.Default
    @Column(name = "claim_amount", precision = 14, scale = 2)
    private BigDecimal claimAmount = BigDecimal.ZERO;

    @Column(name = "defect_summary", length = 500)
    private String defectSummary;

    // OPEN | IN_REPAIR | AWAITING_CORE | APPROVED | SETTLED | COMPLETED | REJECTED
    @Builder.Default
    @Column(nullable = false, length = 30)
    private String status = "OPEN";

    @Column(name = "resolution_notes", length = 500)
    private String resolutionNotes;

    @Column(name = "created_by", length = 100)
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        if (this.createdAt == null) this.createdAt = LocalDateTime.now();
        if (this.status == null || this.status.isBlank()) this.status = "OPEN";
    }
}
