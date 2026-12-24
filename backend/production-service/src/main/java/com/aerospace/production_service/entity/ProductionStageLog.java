package com.aerospace.production_service.entity;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.util.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "production_stage_logs")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProductionStageLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    private Long version;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "production_order_id", nullable = false)
    @ToString.Exclude
    private ProductionOrder productionOrder;

    // Null means an ORDER-LEVEL stage (only ever "Final Assembly" — see
    // ProductionOrderServiceImpl.startAssembly). Every routing-expanded, per-BOM-line
    // stage sets this so all N BOM items can progress their own sequence in parallel.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "production_material_id")
    @ToString.Exclude
    private ProductionMaterial productionMaterial;

    // Position in this BOM line's routing (from RoutingOperation.sequenceNumber).
    // Null for the order-level Final Assembly stage.
    private Integer sequenceNumber;

    // Incremented each time a REWORK disposition sends this same sequence step back
    // for a redo — gating logic always reads the latest attempt for a sequence.
    @Builder.Default
    private Integer attemptNumber = 1;

    // Traceability back to the RoutingOperation template row that generated this stage.
    private Long routingOperationId;

    @Column(nullable = false)
    private String stageName;     // e.g. "Cutting", "Assembly", "Painting", "QA"

    // Copied from the RoutingOperation at routing-expansion time — PRODUCTION stages
    // just report quantity produced; QA_INSPECTION stages make the accept/rework/scrap
    // decision. Null for the order-level Final Assembly stage (productionMaterial null).
    @Enumerated(EnumType.STRING)
    private OperationType operationType;

    private String stageCode;     // internal code e.g. STG-01

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private StageStatus status;

    private Integer quantityIn;   // units entering this stage
    private Integer quantityOut;  // units leaving this stage (after scrap)
    private Integer scrapCount;   // rejected at this stage

    // Loose cross-service references into production-resource-service — no FK, same
    // pattern as routingOperationId above. operatorName stays too, as a denormalized
    // snapshot that survives even if the employee record changes later.
    private Long machineId;
    private Long employeeId;
    private Long toolingId; // set only when the routing operation had a requiredToolingId

    private String operatorName;

    // eDHR (electronic Device History Record): the authenticated login of whoever
    // performed the stage, and the tag of the calibrated tool/gauge used — so each
    // step can be traced to a person and to an in-calibration instrument.
    private String operatorUsername;
    private String calibratedToolTag;

    private String remarks;
    @Column(name = "instructions_snapshot", columnDefinition = "TEXT")
    private String instructionsSnapshot;
    private Long controlledDocumentId;
    private String drawingNumber;
    private String cadFileRef;
    private String cncProgramRef;
    private String cncProgramRevision;

    @Enumerated(EnumType.STRING)
    private SpecialProcessType specialProcessType;

    @Column(length = 120)
    private String acceptanceSpec;

    @Builder.Default
    private Boolean witnessCouponRequired = false;

    @Column(length = 120)
    private String runBatchRef;

    @Column(name = "temperature_c", precision = 10, scale = 2)
    private BigDecimal temperatureC;

    @Column(name = "pressure_bar", precision = 10, scale = 3)
    private BigDecimal pressureBar;

    private Integer soakDurationMinutes;

    @Column(length = 100)
    private String ndtMethod;

    @Column(length = 120)
    private String witnessCouponRef;

    @Enumerated(EnumType.STRING)
    private WitnessCouponResult witnessCouponResult;

    @Column(length = 150)
    private String nadcapCertSnapshot;

    @Builder.Default
    private Boolean riiRequired = false;

    @Column(length = 100)
    private String riiInspectorUsername;

    @Column(length = 150)
    private String riiInspectorFullName;

    @Column(length = 64)
    private String riiInspectorBadge;

    private LocalDateTime riiStampedAt;

    @Column(length = 255)
    private String riiRemarks;

    @OneToMany(mappedBy = "stageLog", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sequenceNo ASC")
    @Builder.Default
    private List<ProductionStageMeasurement> measurements = new ArrayList<>();

    private LocalDateTime startedAt;
    private LocalDateTime completedAt;

    // Step 6B: Finite-Capacity Scheduling & Work-Centre Gantt
    private LocalDateTime scheduledStart;
    private LocalDateTime scheduledEnd;
    private Long scheduledMachineId;
    @Column(length = 100)
    private String scheduledMachineCode;
    private Integer durationMinutes;
    private Long machineReservationId;

    // Step 6C: Stage Actual Cost Capture
    @Column(name = "actual_minutes")
    private Integer actualMinutes;

    @Column(name = "labour_cost", precision = 14, scale = 2)
    private BigDecimal labourCost;

    @Column(name = "overhead_cost", precision = 14, scale = 2)
    private BigDecimal overheadCost;

    @Column(name = "tooling_amortization_cost", precision = 14, scale = 2)
    private BigDecimal toolingAmortizationCost;

    @Column(nullable = false)
    private LocalDateTime loggedAt;

    @PrePersist
    protected void onCreate() {
        this.loggedAt = LocalDateTime.now();
    }

    public enum StageStatus {
        PENDING,
        IN_PROGRESS,
        COMPLETED,
        FAILED
    }
}