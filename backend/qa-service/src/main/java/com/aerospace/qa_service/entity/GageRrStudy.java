package com.aerospace.qa_service.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

// AIAG MSA 4th Ed. Gage Repeatability & Reproducibility (%GRR) study for a gauge.
@Entity
@Table(name = "qa_gage_rr_studies")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GageRrStudy {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "equipment_id", nullable = false)
    @ToString.Exclude
    private Equipment equipment;

    @Column(nullable = false)
    private LocalDateTime studyDate;

    @Column(length = 120)
    private String conductedBy;

    @Column(nullable = false, length = 150)
    private String partCharacteristic;

    @Column(nullable = false, precision = 14, scale = 4)
    private BigDecimal toleranceWidth;

    @Column(nullable = false)
    private Integer numOperators;

    @Column(nullable = false)
    private Integer numParts;

    @Column(nullable = false)
    private Integer numTrials;

    @Column(nullable = false, precision = 14, scale = 4)
    private BigDecimal repeatabilityEv;

    @Column(nullable = false, precision = 14, scale = 4)
    private BigDecimal reproducibilityAv;

    @Column(precision = 14, scale = 4)
    private BigDecimal partVariationPv;

    @Column(nullable = false, precision = 14, scale = 4)
    private BigDecimal grrCombined;

    @Column(nullable = false, precision = 8, scale = 2)
    private BigDecimal grrPercentTolerance;

    private Integer ndc;

    @Column(nullable = false, length = 30)
    private String status; // ACCEPTABLE (<=10%), MARGINAL (10-30%), UNACCEPTABLE (>30%)

    @Column(length = 1000)
    private String remarks;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        if (this.studyDate == null) this.studyDate = LocalDateTime.now();
        if (this.createdAt == null) this.createdAt = LocalDateTime.now();
    }
}
