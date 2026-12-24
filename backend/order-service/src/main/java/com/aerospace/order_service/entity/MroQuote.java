package com.aerospace.order_service.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "mro_quotes")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MroQuote {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "quote_number", nullable = false, unique = true, length = 40)
    private String quoteNumber;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "aircraft_id", nullable = false)
    @ToString.Exclude
    private MroAircraft aircraft;

    @Column(name = "customer_name", nullable = false, length = 200)
    private String customerName;

    // TIME_AND_MATERIALS | FLAT_RATE | NOT_TO_EXCEED
    @Column(name = "quote_type", nullable = false, length = 30)
    private String quoteType;

    @Builder.Default
    @Column(name = "estimated_labour_hours", nullable = false, precision = 10, scale = 2)
    private BigDecimal estimatedLabourHours = BigDecimal.ZERO;

    @Builder.Default
    @Column(name = "labour_rate", nullable = false, precision = 10, scale = 2)
    private BigDecimal labourRate = new BigDecimal("95.00");

    @Builder.Default
    @Column(name = "estimated_material_cost", nullable = false, precision = 14, scale = 2)
    private BigDecimal estimatedMaterialCost = BigDecimal.ZERO;

    @Column(name = "flat_rate_amount", precision = 14, scale = 2)
    private BigDecimal flatRateAmount;

    @Column(name = "nte_cap_amount", precision = 14, scale = 2)
    private BigDecimal nteCapAmount;

    @Builder.Default
    @Column(name = "quoted_total", nullable = false, precision = 14, scale = 2)
    private BigDecimal quotedTotal = BigDecimal.ZERO;

    // DRAFT | SENT | APPROVED | REJECTED
    @Builder.Default
    @Column(nullable = false, length = 20)
    private String status = "DRAFT";

    @Column(name = "approved_by", length = 100)
    private String approvedBy;

    @Column(name = "approved_at")
    private LocalDateTime approvedAt;

    @Column(length = 500)
    private String notes;

    @Column(name = "created_by", length = 100)
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        if (this.createdAt == null) this.createdAt = LocalDateTime.now();
        if (this.status == null || this.status.isBlank()) this.status = "DRAFT";
    }
}
