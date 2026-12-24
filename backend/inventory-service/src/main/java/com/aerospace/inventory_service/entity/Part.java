package com.aerospace.inventory_service.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Part {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(unique = true, nullable = false)
    private String skuCode; // ERP standard: unique internal code

    private String partType; // e.g., "RAW_MATERIAL", "CONSUMABLE"

    // Make-or-buy: only BUY / MAKE_OR_BUY items can go on a Purchase Requisition or PO.
    @Enumerated(EnumType.STRING)
    @Builder.Default
    @ColumnDefault("'BUY'")
    @Column(name = "procurement_type", nullable = false, length = 20)
    private ProcurementType procurementType = ProcurementType.BUY;
    private String uom;      // Unit of Measure: "EA", "KG", "LTR"
    private String criticality; // LOW, MEDIUM, HIGH
    private Integer reorderLevel;

    // Planning levels (ITM-BR-006: minStock <= reorderLevel <= maxStock)
    private Integer minStock;
    private Integer maxStock;
    private Integer safetyStock;
    private Integer leadTimeDays;

    // Item lifecycle: ACTIVE, INACTIVE, DISCONTINUED (defaults to ACTIVE)
    @Builder.Default
    private String status = "ACTIVE";

    // Tracking flags (ITM-BR-002: batchRequired and serialRequired are mutually exclusive)
    // ColumnDefault is required here (not just @Builder.Default) so Hibernate's ALTER TABLE
    // on an existing, non-empty table can add these NOT NULL boolean columns without failing.
    @Builder.Default
    @ColumnDefault("true")
    @Column(nullable = false)
    private boolean batchRequired = true;

    @Builder.Default
    @ColumnDefault("false")
    @Column(nullable = false)
    private boolean serialRequired = false;

    // ITM-BR-003: if true, shelfLifeDays + expiry date on receipt become mandatory
    @Builder.Default
    @ColumnDefault("false")
    @Column(nullable = false)
    private boolean expiryTracking = false;

    private Integer shelfLifeDays;

    // GRN-FR-003: if true, GRN receipts route to PENDING_QA; if false, straight to APPROVED
    @Builder.Default
    @ColumnDefault("true")
    @Column(nullable = false)
    private boolean qcRequired = true;

    // Module 2 (Step 2C): Life-Limited Part (LLP) thresholds
    @Builder.Default
    @ColumnDefault("false")
    @Column(name = "life_limited", nullable = false)
    private boolean lifeLimited = false;

    @Column(name = "life_limit_hours", precision = 12, scale = 2)
    private BigDecimal lifeLimitHours;

    @Column(name = "life_limit_cycles")
    private Integer lifeLimitCycles;

    @Column(name = "life_limit_days")
    private Integer lifeLimitDays;
    // Module 2 (Step 2D): Out-Time Tracking (Prepregs / Adhesives / Sealants)
    @Builder.Default
    @ColumnDefault("false")
    @Column(name = "out_time_tracked", nullable = false)
    private boolean outTimeTracked = false;

    @Column(name = "max_out_time_minutes")
    private Integer maxOutTimeMinutes;

    @Column(name = "storage_temp_range", length = 100)
    private String storageTempRange;

    // Soft reference to procurement-service's Supplier (separate DB — no FK possible).
    // When set, an auto-raised shortage PO goes to this supplier; when null, the
    // shortage consumer falls back to the first CERTIFIED supplier (same fallback
    // procurement-service already uses for its low-stock auto-draft-PO).
    private Long preferredSupplierId;

    // Item-master reference pricing — shown when adding this part to a Work
    // Order; distinct from a PO's own negotiated unitPrice (POLineItem.unitPrice).
    private BigDecimal unitPrice;
    private BigDecimal taxRatePercent;

    // GST product classification code — snapshotted onto a PO line item when this
    // part is added to a Purchase Order (see POLineItem.hsnCode).
    private String hsnCode;

    @Column(length = 2000)
    private String description;

    // Module 1 (PLM): Engineering Revision & Configuration Control (AS9100 §8.1.2)
    @Builder.Default
    @ColumnDefault("'A'")
    @Column(nullable = false, length = 20)
    private String revision = "A";

    @Column(name = "drawing_number", length = 100)
    private String drawingNumber;

    @Column(length = 255)
    private String specification;

    @Column(name = "effectivity_from_date")
    private LocalDate effectivityFromDate;

    @Column(name = "effectivity_serial_from", length = 100)
    private String effectivitySerialFrom;

    @Column(name = "effectivity_serial_to", length = 100)
    private String effectivitySerialTo;

    // Module 5 (Step 5A): Trade Compliance & Export Control Classification (ITAR / EAR)
    @Builder.Default
    @ColumnDefault("false")
    @Column(name = "export_controlled", nullable = false)
    private boolean exportControlled = false;

    @Builder.Default
    @ColumnDefault("'NONE'")
    @Column(name = "export_control_regime", nullable = false, length = 20)
    private String exportControlRegime = "NONE"; // NONE | EAR | ITAR

    @Column(name = "eccn_or_usml_code", length = 60)
    private String eccnOrUsmlCode; // e.g. USML Cat VIII(h)(1) or ECCN 9A991

    @Builder.Default
    @ColumnDefault("'STANDARD'")
    @Column(name = "minimum_clearance_level", nullable = false, length = 40)
    private String minimumClearanceLevel = "STANDARD"; // STANDARD | EXPORT_CONTROLLED | ITAR_RESTRICTED

    @Version
    @Builder.Default
    @Column(nullable = false, columnDefinition = "bigint default 0")
    private Long version = 0L;

    @CreationTimestamp
    @Column(updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    private LocalDateTime updatedAt;

    private String createdBy;
    private String updatedBy;

    @PrePersist
    private void stampCreatedBy(){
        String actor = currentActor();
        this.createdBy = actor;
        this.updatedBy = actor;
    }

    @PreUpdate
    private void stampUpdateBy() {
        this.updatedBy = currentActor();
    }

    private static String currentActor() {
        var context = SecurityContextHolder.getContext();
        var authentication = context != null ? context.getAuthentication() : null;
        return authentication != null ? authentication.getName() : "SYSTEM";
    }
}
