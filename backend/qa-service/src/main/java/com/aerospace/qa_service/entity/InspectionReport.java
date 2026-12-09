package com.aerospace.qa_service.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

// One row per QA inspection decision made on a batch
// A single batch can have multiple inspection records over its lifetime
@Entity
@Table(name = "inspection_report")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InspectionReport {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // Links back to inventory — same partId used in StockBalance
    @Column(nullable = false)
    private Long partId;

    @Column(nullable = false)
    private String batchNumber;

    // APPROVED or REJECTED
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private QADecision decision;

    // QA engineer's inspection notes — required for aerospace traceability
    @Column(nullable = false)
    private String remarks;

    // How much of the inspected batch was accepted vs rejected — together they must equal
    // the batch's total pending quantity at inspection time (see InspectionServiceImpl).
    private Integer approvedQty;
    private Integer rejectedQty;

    // The acceptance standard/spec applied for this inspection — distinct from `remarks`
    // (the inspector's free-form notes).
    @Column(length = 2000)
    private String criteria;

    // Optional: certificate or test report reference
    private String certificateNumber;

    @Column(name = "equipment_asset_tag")
    private String equipmentAssetTag;

    // Who made the decision
    private String inspectorName;           // display name (full name, or username if none)

    @Column(name = "inspector_username")
    private String inspectorUsername;       // unique login ID of the QA signer

    // Dual Sign-Off: Operator Stamp (Technician) + QA Inspector Badge
    @Column(name = "operator_name")
    private String operatorName;            // display name (full name, or username if none)

    @Column(name = "operator_username")
    private String operatorUsername;        // unique login ID of the verified operator

    @Column(name = "operator_stamp_code")
    private String operatorStampCode;

    @Column(name = "operator_signed_at")
    private LocalDateTime operatorSignedAt;

    @Column(name = "qa_badge_number")
    private String qaBadgeNumber;

    @Column(name = "qa_signed_at")
    private LocalDateTime qaSignedAt;

    // When the inspection happened
    @Column(nullable = false)
    private LocalDateTime inspectedAt;

    // When this record was published to Kafka (null until published)
    private LocalDateTime publishedAt;

    // Track if Kafka publish succeeded
    @Column(nullable = false)
    @Builder.Default
    private boolean publishedToInventory = false;

    @PrePersist
    protected void onCreate() {
        this.inspectedAt = LocalDateTime.now();
    }
}