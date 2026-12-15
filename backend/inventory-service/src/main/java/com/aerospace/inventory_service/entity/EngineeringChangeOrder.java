package com.aerospace.inventory_service.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "engineering_change_orders")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EngineeringChangeOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "eco_number", nullable = false, unique = true, length = 40)
    private String ecoNumber;

    @Column(name = "part_id", nullable = false)
    private Long partId;

    @Column(name = "part_sku_code", nullable = false, length = 100)
    private String partSkuCode;

    @Column(name = "part_name", nullable = false, length = 255)
    private String partName;

    @Column(name = "current_revision", nullable = false, length = 20)
    private String currentRevision;

    @Column(name = "proposed_revision", nullable = false, length = 20)
    private String proposedRevision;

    @Column(name = "proposed_drawing_number", length = 100)
    private String proposedDrawingNumber;

    @Column(name = "proposed_specification", length = 255)
    private String proposedSpecification;

    @Enumerated(EnumType.STRING)
    @Column(name = "change_type", nullable = false, length = 40)
    @Builder.Default
    private EcnChangeType changeType = EcnChangeType.REVISION_UPGRADE;

    @Column(name = "change_reason", nullable = false, length = 2000)
    private String changeReason;

    @Column(name = "impact_summary_json", columnDefinition = "TEXT")
    private String impactSummaryJson;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    @Builder.Default
    private EcnStatus status = EcnStatus.DRAFT;

    @Column(name = "eng_approved_by", length = 100)
    private String engApprovedBy;
    @Column(name = "eng_approved_at")
    private LocalDateTime engApprovedAt;
    @Column(name = "eng_remarks", length = 500)
    private String engRemarks;

    @Column(name = "qa_approved_by", length = 100)
    private String qaApprovedBy;
    @Column(name = "qa_approved_at")
    private LocalDateTime qaApprovedAt;
    @Column(name = "qa_remarks", length = 500)
    private String qaRemarks;

    @Column(name = "customer_mrb_required", nullable = false)
    @Builder.Default
    private boolean customerMrbRequired = false;

    @Column(name = "customer_concession_ref", length = 120)
    private String customerConcessionRef;

    @Column(name = "mrb_approved_by", length = 100)
    private String mrbApprovedBy;
    @Column(name = "mrb_approved_at")
    private LocalDateTime mrbApprovedAt;
    @Column(name = "mrb_remarks", length = 500)
    private String mrbRemarks;

    @Column(name = "cutover_date")
    private LocalDate cutoverDate;

    @Column(name = "implemented_by", length = 100)
    private String implementedBy;
    @Column(name = "implemented_at")
    private LocalDateTime implementedAt;

    @Column(name = "triggered_fai_number", length = 60)
    private String triggeredFaiNumber;

    // Notes from the cut-over (e.g. why the Delta FAI could not be opened automatically).
    @Column(name = "cutover_notes", length = 1000)
    private String cutoverNotes;

    @Column(name = "rejection_reason", length = 500)
    private String rejectionReason;

    @Column(name = "created_by", length = 100)
    private String createdBy;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}