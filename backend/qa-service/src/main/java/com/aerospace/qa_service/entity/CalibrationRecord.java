package com.aerospace.qa_service.entity;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

// Append-only — one row per calibration event, never edited after the fact
// (same "immutable history row" idea as procurement-service's POApprovalHistory).
@Entity
@Table(name = "qa_calibration_record")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CalibrationRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "equipment_id", nullable = false)
    private Equipment equipment;

    @Column(nullable = false)
    private LocalDateTime calibratedAt;

    private String performedBy;
    @Column(name = "performed_by_username")
    private String performedByUsername;

    // External cal-lab certificate reference — freeform, same convention as
    // InspectionReport.certificateNumber.
    private String certificateNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private CalibrationResult result;

    @Column(length = 2000)
    private String remarks;

    // Server-computed = calibratedAt + equipment.calibrationFrequencyDays at record time —
    // never trust a client-sent due date.
    @Column(nullable = false)
    private LocalDateTime nextDueAt;

    // Step 3C: ISO 17025 traceability & As-Found / As-Left readings
    @Column(name = "iso17025_lab_accreditation", length = 120)
    private String iso17025LabAccreditation;

    @Column(name = "reference_standard_id", length = 120)
    private String referenceStandardId;

    @Column(name = "measurement_uncertainty", length = 80)
    private String measurementUncertainty;

    @Column(precision = 14, scale = 4)
    private BigDecimal nominalReference;

    @Column(precision = 14, scale = 4)
    private BigDecimal toleranceLimit;

    @Column(precision = 14, scale = 4)
    private BigDecimal asFoundReading;

    @Column(precision = 14, scale = 4)
    private BigDecimal asLeftReading;

    private Boolean asFoundInTolerance;
    private Boolean asLeftInTolerance;

    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
    }
}
