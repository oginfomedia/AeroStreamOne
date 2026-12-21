package com.aerospace.production_service.dto;

import com.aerospace.production_service.entity.OperationType;
import com.aerospace.production_service.entity.SpecialProcessType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.util.*;

// Used both as request (create/update) and response shape for a routing operation line.
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RoutingOperationDTO {
    private Long id;
    private Integer sequenceNumber;
    private String operationName;
    private OperationType operationType;
    private String operationCode;
    private Integer expectedDurationMinutes;
    private String workstation;
    private SpecialProcessType specialProcessType;
    private String acceptanceSpec;
    private Boolean witnessCouponRequired;
    private Boolean riiRequired;
    private String instructions;
    private Long controlledDocumentId;
    private String drawingNumber;
    private String cadFileRef;
    private String cncProgramRef;
    private String cncProgramRevision;
    private List<RoutingOperationParameterDTO> parameters;

    private Long preferredMachineId;
    private String preferredMachineCode;
    private Long preferredEmployeeId;
    private String preferredEmployeeName;

    private Long requiredSkillId;
    private String requiredSkillName;
    private Integer minimumSkillLevel;

    private Long requiredToolingId;
    private String requiredToolingName;
}
