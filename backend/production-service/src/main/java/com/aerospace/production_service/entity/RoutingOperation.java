package com.aerospace.production_service.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.util.*;
import lombok.*;

@Entity
@Table(name = "routing_operations")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RoutingOperation {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "routing_template_id", nullable = false)
    @ToString.Exclude
    private RoutingTemplate routingTemplate;

    @Column(nullable = false)
    private Integer sequenceNumber;

    @Column(nullable = false)
    private String operationName; // e.g. "Cutting", "Drilling"

    @Enumerated(EnumType.STRING)
    @Builder.Default
    private OperationType operationType = OperationType.PRODUCTION;

    private String operationCode;
    private Integer expectedDurationMinutes;
    private String workstation;

    @Enumerated(EnumType.STRING)
    private SpecialProcessType specialProcessType;

    @Column(length = 120)
    private String acceptanceSpec;

    @Builder.Default
    private Boolean witnessCouponRequired = false;

    @Builder.Default
    private Boolean riiRequired = false;

    @Column(columnDefinition = "TEXT")
    private String instructions;

    private Long controlledDocumentId;
    private String drawingNumber;
    private String cadFileRef;
    private String cncProgramRef;
    private String cncProgramRevision;

    // Loose cross-service references into production-resource-service — no FK, no
    // validation call. The denormalized code/name is populated by the frontend
    // alongside the id whenever the user picks from a dropdown, same as how
    // partNumber selection already auto-fills Name/Description elsewhere.
    private Long preferredMachineId;
    private String preferredMachineCode;
    private Long preferredEmployeeId;
    private String preferredEmployeeName;

    // A formal requirement, unlike the "preferred" fields above — if set, startStage
    // rejects any employee who doesn't hold this skill at this level. Null means no
    // formal requirement (any active employee is eligible, same as before this existed).
    private Long requiredSkillId;
    private String requiredSkillName;
    private Integer minimumSkillLevel;

    // A formal requirement pointing at ONE specific tool/fixture/jig in
    // production-resource-service's Tooling registry (not a category match like
    // requiredSkillId) — if set, startStage automatically occupies this exact tool
    // and blocks if it isn't ACTIVE and FREE. Null means no tool is required.
    private Long requiredToolingId;
    private String requiredToolingName;

    // Step 6C: Standard Hourly Cost Rates on Routing Operation
    @Column(name = "standard_labour_rate", precision = 10, scale = 2)
    private BigDecimal standardLabourRate;

    @Column(name = "standard_overhead_rate", precision = 10, scale = 2)
    private BigDecimal standardOverheadRate;

    @OneToMany(mappedBy = "routingOperation", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sequenceNo ASC")
    @Builder.Default
    private List<RoutingOperationParameter> parameters = new ArrayList<>();
}
