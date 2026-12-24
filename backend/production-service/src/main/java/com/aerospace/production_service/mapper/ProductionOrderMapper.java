package com.aerospace.production_service.mapper;

import com.aerospace.production_service.dto.*;
import com.aerospace.production_service.entity.*;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;

@Component
public class ProductionOrderMapper {

    public ProductionOrder toEntity(ProductionOrderRequestDTO dto) {
        if (dto == null) return null;
        return ProductionOrder.builder()
                .productName(dto.getProductName())
                .productCode(dto.getProductCode())
                .aircraftType(dto.getAircraftType())
                .woNumber(dto.getWoNumber())
                .workOrderId(dto.getWorkOrderId())
                .plannedQuantity(dto.getPlannedQuantity())
                .priority(dto.getPriority())
                .plannedStartDate(dto.getPlannedStartDate())
                .plannedEndDate(dto.getPlannedEndDate())
                .productionLine(dto.getProductionLine())
                .assignedTeam(dto.getAssignedTeam())
                .supervisorName(dto.getSupervisorName())
                .createdBy(dto.getCreatedBy())
                .qualityStandard(dto.getQualityStandard())
                .qualityNotes(dto.getQualityNotes())
                .batchNumber(dto.getBatchNumber())
                .remarks(dto.getRemarks())
                .status(ProductionOrderStatus.PLANNED)
                .outputPartId(dto.getOutputPartId())
                .outputPartNumber(dto.getOutputPartNumber())
                .programCode(dto.getProgramCode())
                .contractNumber(dto.getContractNumber())
                .standardLabourRate(dto.getStandardLabourRate() != null
                        ? dto.getStandardLabourRate() : new java.math.BigDecimal("45.00"))
                .standardOverheadRate(dto.getStandardOverheadRate() != null
                        ? dto.getStandardOverheadRate() : new java.math.BigDecimal("60.00"))
                .build();
    }

    public ProductionOrderResponseDTO toDTO(ProductionOrder order) {
        if (order == null) return null;

        double completion = 0.0;
        if (order.getPlannedQuantity() != null && order.getPlannedQuantity() > 0
                && order.getProducedQuantity() != null) {
            completion = (order.getProducedQuantity() * 100.0) / order.getPlannedQuantity();
        }

        return ProductionOrderResponseDTO.builder()
                .id(order.getId())
                .poNumber(order.getPoNumber())
                .woNumber(order.getWoNumber())
                .workOrderId(order.getWorkOrderId())
                .productName(order.getProductName())
                .productCode(order.getProductCode())
                .aircraftType(order.getAircraftType())
                .plannedQuantity(order.getPlannedQuantity())
                .producedQuantity(order.getProducedQuantity())
                .rejectedQuantity(order.getRejectedQuantity())
                .status(order.getStatus())
                .priority(order.getPriority())
                .plannedStartDate(order.getPlannedStartDate())
                .plannedEndDate(order.getPlannedEndDate())
                .actualStartDate(order.getActualStartDate())
                .actualEndDate(order.getActualEndDate())
                .productionLine(order.getProductionLine())
                .assignedTeam(order.getAssignedTeam())
                .supervisorName(order.getSupervisorName())
                .createdBy(order.getCreatedBy())
                .qualityStandard(order.getQualityStandard())
                .qualityNotes(order.getQualityNotes())
                .qualityPassed(order.getQualityPassed())
                .batchNumber(order.getBatchNumber())
                .remarks(order.getRemarks())
                .closureNotes(order.getClosureNotes())
                .createdAt(order.getCreatedAt())
                .updatedAt(order.getUpdatedAt())
                .completionPercentage(Math.min(completion, 100.0))
                .materials(mapMaterials(order.getMaterials()))
                .stageLogs(mapStageLogs(order.getStageLogs()))
                .outputPartId(order.getOutputPartId())
                .outputPartNumber(order.getOutputPartNumber())
                .programCode(order.getProgramCode())
                .contractNumber(order.getContractNumber())
                .standardLabourRate(order.getStandardLabourRate())
                .standardOverheadRate(order.getStandardOverheadRate())
                .build();
    }

    public ProductionMaterialDTO toMaterialDTO(ProductionMaterial m) {
        if (m == null) return null;
        return ProductionMaterialDTO.builder()
                .id(m.getId())
                .partId(m.getPartId())
                .partName(m.getPartName())
                .partNumber(m.getPartNumber())
                .batchNumber(m.getBatchNumber())
                .materialIssueNumber(m.getMaterialIssueNumber())
                .serialNumbers(m.getSerialNumbers())
                .heatLotNumber(m.getHeatLotNumber())
                .quantityRequired(m.getQuantityRequired())
                .quantityConsumed(m.getQuantityConsumed())
                .quantityWasted(m.getQuantityWasted())
                .status(m.getStatus())
                .remarks(m.getRemarks())
                .readyForAssembly(m.getReadyForAssembly())
                .build();
    }

    public StageLogResponseDTO toStageLogDTO(ProductionStageLog log) {
        if (log == null) return null;
        return StageLogResponseDTO.builder()
                .id(log.getId())
                .productionMaterialId(log.getProductionMaterial() != null ? log.getProductionMaterial().getId() : null)
                .sequenceNumber(log.getSequenceNumber())
                .attemptNumber(log.getAttemptNumber())
                .routingOperationId(log.getRoutingOperationId())
                .operationType(log.getOperationType())
                .stageName(log.getStageName())
                .stageCode(log.getStageCode())
                .status(log.getStatus())
                .quantityIn(log.getQuantityIn())
                .quantityOut(log.getQuantityOut())
                .scrapCount(log.getScrapCount())
                .machineId(log.getMachineId())
                .employeeId(log.getEmployeeId())
                .toolingId(log.getToolingId())
                .operatorName(log.getOperatorName())
                .operatorUsername(log.getOperatorUsername())
                .calibratedToolTag(log.getCalibratedToolTag())
                .remarks(log.getRemarks())
                .instructionsSnapshot(log.getInstructionsSnapshot())
                .controlledDocumentId(log.getControlledDocumentId())
                .drawingNumber(log.getDrawingNumber())
                .cadFileRef(log.getCadFileRef())
                .cncProgramRef(log.getCncProgramRef())
                .cncProgramRevision(log.getCncProgramRevision())
                .specialProcessType(log.getSpecialProcessType())
                .acceptanceSpec(log.getAcceptanceSpec())
                .witnessCouponRequired(log.getWitnessCouponRequired())
                .runBatchRef(log.getRunBatchRef())
                .temperatureC(log.getTemperatureC())
                .pressureBar(log.getPressureBar())
                .soakDurationMinutes(log.getSoakDurationMinutes())
                .ndtMethod(log.getNdtMethod())
                .witnessCouponRef(log.getWitnessCouponRef())
                .witnessCouponResult(log.getWitnessCouponResult())
                .nadcapCertSnapshot(log.getNadcapCertSnapshot())
                .riiRequired(log.getRiiRequired())
                .riiInspectorUsername(log.getRiiInspectorUsername())
                .riiInspectorFullName(log.getRiiInspectorFullName())
                .riiInspectorBadge(log.getRiiInspectorBadge())
                .riiStampedAt(log.getRiiStampedAt())
                .riiRemarks(log.getRiiRemarks())
                .measurements(mapMeasurements(log.getMeasurements()))
                .startedAt(log.getStartedAt())
                .completedAt(log.getCompletedAt())
                .scheduledStart(log.getScheduledStart())
                .scheduledEnd(log.getScheduledEnd())
                .scheduledMachineId(log.getScheduledMachineId())
                .scheduledMachineCode(log.getScheduledMachineCode())
                .durationMinutes(log.getDurationMinutes())
                .machineReservationId(log.getMachineReservationId())
                .loggedAt(log.getLoggedAt())
                .build();
    }

    public SerializedUnitResponseDTO toSerializedUnitDTO(SerializedUnit u) {
        if (u == null) return null;
        ProductionOrder order = u.getProductionOrder();
        return SerializedUnitResponseDTO.builder()
                .id(u.getId())
                .serialNumber(u.getSerialNumber())
                .productionOrderId(order != null ? order.getId() : null)
                .poNumber(order != null ? order.getPoNumber() : null)
                .partId(u.getPartId())
                .partNumber(u.getPartNumber())
                .outputBatchNumber(u.getOutputBatchNumber())
                .status(u.getStatus())
                .builtBy(u.getBuiltBy())
                .builtAt(u.getBuiltAt())
                .createdAt(u.getCreatedAt())
                .build();
    }

    private List<ProductionMaterialDTO> mapMaterials(List<ProductionMaterial> materials) {
        if (materials == null) return Collections.emptyList();
        return materials.stream().map(this::toMaterialDTO).toList();
    }

    private List<StageLogResponseDTO> mapStageLogs(List<ProductionStageLog> logs) {
        if (logs == null) return Collections.emptyList();
        return logs.stream().map(this::toStageLogDTO).toList();
    }

    public List<StageMeasurementResponseDTO> mapMeasurements(List<ProductionStageMeasurement> list) {
        if (list == null) return Collections.emptyList();
        return list.stream().map(m -> StageMeasurementResponseDTO.builder()
                .id(m.getId())
                .sequenceNo(m.getSequenceNo())
                .paramName(m.getParamName())
                .nominalValue(m.getNominalValue())
                .tolerancePlus(m.getTolerancePlus())
                .toleranceMinus(m.getToleranceMinus())
                .unit(m.getUnit())
                .critical(m.isCritical())
                .actualValue(m.getActualValue())
                .inTolerance(m.getInTolerance())
                .gaugeAssetTag(m.getGaugeAssetTag())
                .measuredBy(m.getMeasuredBy())
                .measuredAt(m.getMeasuredAt())
                .build()).toList();
    }
}
