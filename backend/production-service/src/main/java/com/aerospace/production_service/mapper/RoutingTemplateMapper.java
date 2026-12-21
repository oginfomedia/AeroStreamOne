package com.aerospace.production_service.mapper;

import com.aerospace.production_service.dto.RoutingOperationDTO;
import com.aerospace.production_service.dto.RoutingOperationParameterDTO;
import com.aerospace.production_service.dto.RoutingTemplateResponseDTO;
import com.aerospace.production_service.entity.RoutingOperation;
import com.aerospace.production_service.entity.RoutingTemplate;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;

@Component
public class RoutingTemplateMapper {

    public RoutingTemplateResponseDTO toDTO(RoutingTemplate template) {
        if (template == null) return null;

        List<RoutingOperationDTO> ops = template.getOperations().stream()
                .sorted(Comparator.comparing(RoutingOperation::getSequenceNumber))
                .map(this::toOperationDTO)
                .toList();

        return RoutingTemplateResponseDTO.builder()
                .id(template.getId())
                .partNumber(template.getPartNumber())
                .name(template.getName())
                .description(template.getDescription())
                .isActive(template.getIsActive())
                .revisionNumber(template.getRevisionNumber())
                .supersedesId(template.getSupersedesId())
                .isCurrentRevision(template.getIsCurrentRevision())
                .createdAt(template.getCreatedAt())
                .updatedAt(template.getUpdatedAt())
                .operations(ops)
                .build();
    }

    public RoutingOperationDTO toOperationDTO(RoutingOperation op) {
        return RoutingOperationDTO.builder()
                .id(op.getId())
                .sequenceNumber(op.getSequenceNumber())
                .operationName(op.getOperationName())
                .operationType(op.getOperationType())
                .operationCode(op.getOperationCode())
                .expectedDurationMinutes(op.getExpectedDurationMinutes())
                .workstation(op.getWorkstation())
                .specialProcessType(op.getSpecialProcessType())
                .acceptanceSpec(op.getAcceptanceSpec())
                .witnessCouponRequired(Boolean.TRUE.equals(op.getWitnessCouponRequired()))
                .riiRequired(Boolean.TRUE.equals(op.getRiiRequired()))
                .instructions(op.getInstructions())
                .controlledDocumentId(op.getControlledDocumentId())
                .drawingNumber(op.getDrawingNumber())
                .cadFileRef(op.getCadFileRef())
                .cncProgramRef(op.getCncProgramRef())
                .cncProgramRevision(op.getCncProgramRevision())
                .parameters(op.getParameters() == null ? List.of() : op.getParameters().stream()
                        .map(p -> RoutingOperationParameterDTO.builder()
                                .id(p.getId())
                                .sequenceNo(p.getSequenceNo())
                                .paramName(p.getParamName())
                                .nominalValue(p.getNominalValue())
                                .tolerancePlus(p.getTolerancePlus())
                                .toleranceMinus(p.getToleranceMinus())
                                .unit(p.getUnit())
                                .critical(p.isCritical())
                                .build())
                        .toList())
                .preferredMachineId(op.getPreferredMachineId())
                .preferredMachineCode(op.getPreferredMachineCode())
                .preferredEmployeeId(op.getPreferredEmployeeId())
                .preferredEmployeeName(op.getPreferredEmployeeName())
                .requiredSkillId(op.getRequiredSkillId())
                .requiredSkillName(op.getRequiredSkillName())
                .minimumSkillLevel(op.getMinimumSkillLevel())
                .requiredToolingId(op.getRequiredToolingId())
                .requiredToolingName(op.getRequiredToolingName())
                .build();
    }
}
