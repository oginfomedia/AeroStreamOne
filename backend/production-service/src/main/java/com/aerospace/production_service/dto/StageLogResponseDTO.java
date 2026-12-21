package com.aerospace.production_service.dto;

import com.aerospace.production_service.entity.OperationType;
import com.aerospace.production_service.entity.ProductionStageLog.StageStatus;
import com.aerospace.production_service.entity.SpecialProcessType;
import com.aerospace.production_service.entity.WitnessCouponResult;
import lombok.*;
import java.math.BigDecimal;
import java.util.*;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StageLogResponseDTO {

    private Long id;
    private Long productionMaterialId; // null for the order-level Final Assembly stage
    private Integer sequenceNumber;
    private Integer attemptNumber;
    private Long routingOperationId;
    private OperationType operationType;
    private String stageName;
    private String stageCode;
    private StageStatus status;
    private Integer quantityIn;
    private Integer quantityOut;
    private Integer scrapCount;
    private Long machineId;
    private Long employeeId;
    private Long toolingId;
    private String operatorName;
    private String operatorUsername;   // authenticated login (JWT subject) — eDHR sign-off
    private String calibratedToolTag;
    private String remarks;
    private String instructionsSnapshot;
    private Long controlledDocumentId;
    private String drawingNumber;
    private String cadFileRef;
    private String cncProgramRef;
    private String cncProgramRevision;
    private SpecialProcessType specialProcessType;
    private String acceptanceSpec;
    private Boolean witnessCouponRequired;
    private String runBatchRef;
    private BigDecimal temperatureC;
    private BigDecimal pressureBar;
    private Integer soakDurationMinutes;
    private String ndtMethod;
    private String witnessCouponRef;
    private WitnessCouponResult witnessCouponResult;
    private String nadcapCertSnapshot;
    private Boolean riiRequired;
    private String riiInspectorUsername;
    private String riiInspectorFullName;
    private String riiInspectorBadge;
    private LocalDateTime riiStampedAt;
    private String riiRemarks;
    private List<StageMeasurementResponseDTO> measurements;
    private LocalDateTime startedAt;
    private LocalDateTime completedAt;
    private LocalDateTime scheduledStart;
    private LocalDateTime scheduledEnd;
    private Long scheduledMachineId;
    private String scheduledMachineCode;
    private Integer durationMinutes;
    private Long machineReservationId;
    private LocalDateTime loggedAt;
}
