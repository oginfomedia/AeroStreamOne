package com.aerospace.qa_service.service.impl;

import com.aerospace.qa_service.dto.CalibrationRecordResponseDTO;
import com.aerospace.qa_service.dto.CalibrationRequestDTO;
import com.aerospace.qa_service.dto.EquipmentRequestDTO;
import com.aerospace.qa_service.dto.CalibrationUsabilityDTO;
import com.aerospace.qa_service.dto.EquipmentResponseDTO;
import com.aerospace.qa_service.dto.GageRrRequestDTO;
import com.aerospace.qa_service.dto.GageRrResponseDTO;
import com.aerospace.qa_service.dto.OutOfToleranceImpactDTO;
import com.aerospace.qa_service.entity.CalibrationRecord;
import com.aerospace.qa_service.entity.CalibrationResult;
import com.aerospace.qa_service.entity.Equipment;
import com.aerospace.qa_service.entity.EquipmentStatus;
import com.aerospace.qa_service.entity.EquipmentType;
import com.aerospace.qa_service.entity.FaiRecord;
import com.aerospace.qa_service.entity.GageRrStudy;
import com.aerospace.qa_service.entity.InspectionReport;
import com.aerospace.qa_service.event.CalibrationOotEvent;
import com.aerospace.qa_service.event.producer.CalibrationProducer;
import com.aerospace.qa_service.exception.ResourceNotFoundException;
import com.aerospace.qa_service.repository.CalibrationRecordRepository;
import com.aerospace.qa_service.repository.EquipmentRepository;
import com.aerospace.qa_service.repository.FaiRecordRepository;
import com.aerospace.qa_service.repository.GageRrStudyRepository;
import com.aerospace.qa_service.repository.InspectionRepository;
import com.aerospace.qa_service.service.CalibrationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class CalibrationServiceImpl implements CalibrationService {

    private final EquipmentRepository equipmentRepository;
    private final CalibrationRecordRepository calibrationRecordRepository;
    private final GageRrStudyRepository gageRrStudyRepository;
    private final InspectionRepository inspectionRepository;
    private final FaiRecordRepository faiRecordRepository;
    private final CalibrationProducer calibrationProducer;

    @Override
    @Transactional
    public EquipmentResponseDTO registerEquipment(EquipmentRequestDTO dto) {
        if (equipmentRepository.existsByAssetTag(dto.getAssetTag())) {
            throw new IllegalStateException("An equipment item with asset tag '" + dto.getAssetTag() + "' already exists");
        }

        Equipment equipment = Equipment.builder()
                .assetTag(dto.getAssetTag())
                .name(dto.getName())
                .equipmentType(EquipmentType.valueOf(dto.getEquipmentType()))
                .manufacturer(dto.getManufacturer())
                .modelNumber(dto.getModelNumber())
                .location(dto.getLocation())
                .calibrationFrequencyDays(dto.getCalibrationFrequencyDays())
                .status(EquipmentStatus.ACTIVE)
                .build();

        Equipment saved = equipmentRepository.save(equipment);
        log.info("Equipment registered — assetTag: {}, name: {}", saved.getAssetTag(), saved.getName());
        return toEquipmentDTO(saved);
    }

    @Override
    public List<EquipmentResponseDTO> listEquipment(String status) {
        List<Equipment> equipment = status == null
                ? equipmentRepository.findAll()
                : equipmentRepository.findByStatus(EquipmentStatus.valueOf(status));
        return equipment.stream().map(this::toEquipmentDTO).toList();
    }

    @Override
    public EquipmentResponseDTO getEquipmentById(Long id) {
        return toEquipmentDTO(findEquipmentOrThrow(id));
    }

    @Override
    @Transactional
    public CalibrationRecordResponseDTO recordCalibration(Long equipmentId, CalibrationRequestDTO dto) {
        Equipment equipment = findEquipmentOrThrow(equipmentId);
        if (equipment.getStatus() == EquipmentStatus.RETIRED) {
            throw new IllegalStateException("Cannot calibrate RETIRED equipment: " + equipment.getAssetTag());
        }

        CalibrationResult result = CalibrationResult.valueOf(dto.getResult().toUpperCase());
        LocalDateTime calibratedAt = dto.getCalibratedAt() != null ? dto.getCalibratedAt() : LocalDateTime.now();
        LocalDateTime nextDueAt = calibratedAt.plusDays(equipment.getCalibrationFrequencyDays());

        if (dto.getToleranceLimit() != null && dto.getToleranceLimit().signum() <= 0) {
            throw new IllegalArgumentException("Tolerance limit must be greater than zero.");
        }

        Boolean asFoundInTolerance = null;
        if (dto.getNominalReference() != null && dto.getToleranceLimit() != null && dto.getAsFoundReading() != null) {
            BigDecimal dev = dto.getAsFoundReading().subtract(dto.getNominalReference()).abs();
            asFoundInTolerance = dev.compareTo(dto.getToleranceLimit()) <= 0;
            if (!asFoundInTolerance && result == CalibrationResult.PASS) {
                throw new IllegalArgumentException(
                        "As-Found reading (" + dto.getAsFoundReading() + ") is out of tolerance (±"
                                + dto.getToleranceLimit() + " from " + dto.getNominalReference()
                                + ") — record calibration as ADJUSTED (with in-tolerance As-Left) or FAIL.");
            }
            if (!asFoundInTolerance && result == CalibrationResult.ADJUSTED) {
                if (dto.getAsLeftReading() == null
                        || dto.getAsLeftReading().subtract(dto.getNominalReference()).abs()
                                .compareTo(dto.getToleranceLimit()) > 0) {
                    throw new IllegalArgumentException(
                            "ADJUSTED calibration requires an As-Left reading within ±"
                                    + dto.getToleranceLimit() + " of nominal " + dto.getNominalReference() + ".");
                }
            }
        }

        Boolean asLeftInTolerance = null;
        if (dto.getNominalReference() != null && dto.getToleranceLimit() != null && dto.getAsLeftReading() != null) {
            BigDecimal leftDev = dto.getAsLeftReading().subtract(dto.getNominalReference()).abs();
            asLeftInTolerance = leftDev.compareTo(dto.getToleranceLimit()) <= 0;
            if (!asLeftInTolerance && (result == CalibrationResult.PASS || result == CalibrationResult.ADJUSTED)) {
                throw new IllegalArgumentException(
                        "As-Left reading (" + dto.getAsLeftReading() + ") is out of tolerance (±"
                                + dto.getToleranceLimit() + " from " + dto.getNominalReference()
                                + ") — cannot return gauge to service with " + result + "; record FAIL.");
            }
        }

        CalibrationRecord record = CalibrationRecord.builder()
                .equipment(equipment)
                .calibratedAt(calibratedAt)
                .performedBy(dto.getPerformedBy())
                .performedByUsername(dto.getPerformedByUsername())
                .certificateNumber(dto.getCertificateNumber())
                .result(result)
                .remarks(dto.getRemarks())
                .nextDueAt(nextDueAt)
                .iso17025LabAccreditation(blankToNull(dto.getIso17025LabAccreditation()))
                .referenceStandardId(blankToNull(dto.getReferenceStandardId()))
                .measurementUncertainty(blankToNull(dto.getMeasurementUncertainty()))
                .nominalReference(dto.getNominalReference())
                .toleranceLimit(dto.getToleranceLimit())
                .asFoundReading(dto.getAsFoundReading())
                .asLeftReading(dto.getAsLeftReading())
                .asFoundInTolerance(asFoundInTolerance)
                .asLeftInTolerance(asLeftInTolerance)
                .build();

        CalibrationRecord saved = calibrationRecordRepository.save(record);

        equipment.setLastCalibratedAt(calibratedAt);
        equipment.setNextCalibrationDueAt(nextDueAt);
        if (result == CalibrationResult.FAIL) {
            // AS9100 §7.1.5: Failed calibration immediately locks the tool out of service.
            equipment.setStatus(EquipmentStatus.OUT_OF_SERVICE);
        } else if (equipment.getStatus() == EquipmentStatus.OUT_OF_SERVICE) {
            // Re-passing or adjusting a locked-out gauge restores it to ACTIVE.
            equipment.setStatus(EquipmentStatus.ACTIVE);
        }
        equipmentRepository.save(equipment);

        if (result == CalibrationResult.FAIL || Boolean.FALSE.equals(asFoundInTolerance)) {
            publishOutOfToleranceImpact(equipment, saved);
        }

        log.info("Calibration recorded — assetTag: {}, result: {}, status: {}, nextDueAt: {}",
                equipment.getAssetTag(), saved.getResult(), equipment.getStatus(), nextDueAt);
        return toRecordDTO(saved);
    }

    @Override
    public List<CalibrationRecordResponseDTO> getHistory(Long equipmentId) {
        return calibrationRecordRepository.findByEquipmentIdOrderByCalibratedAtDesc(equipmentId)
                .stream().map(this::toRecordDTO).toList();
    }

    @Override
    public List<EquipmentResponseDTO> getDueList(int withinDays) {
        LocalDateTime cutoff = LocalDateTime.now().plusDays(withinDays);
        return equipmentRepository.findByNextCalibrationDueAtBefore(cutoff)
                .stream().map(this::toEquipmentDTO).toList();
    }

        @Override
    public void assertUsableForMeasurement(String assetTag) {
        Equipment eq = equipmentRepository.findByAssetTag(assetTag.trim())
                .orElseThrow(() -> new IllegalArgumentException("Unknown calibrated tool / gauge: " + assetTag));

        if (eq.getStatus() == EquipmentStatus.OUT_OF_SERVICE) {
            throw new IllegalStateException("Calibration lockout: gauge " + eq.getAssetTag()
                    + " is OUT_OF_SERVICE (failed calibration) and cannot be used.");
        }
        if (eq.getStatus() == EquipmentStatus.RETIRED) {
            throw new IllegalStateException("Gauge " + eq.getAssetTag() + " is RETIRED and cannot be used.");
        }
        if (eq.getNextCalibrationDueAt() == null) {
            throw new IllegalStateException("Calibration lockout: gauge " + eq.getAssetTag()
                    + " has never been calibrated.");
        }
        if (eq.getNextCalibrationDueAt().isBefore(LocalDateTime.now())) {
            throw new IllegalStateException("Calibration lockout: gauge " + eq.getAssetTag()
                    + " is OVERDUE (was due on " + eq.getNextCalibrationDueAt().toLocalDate() + ").");
        }
        if (gageRrStudyRepository != null) {
            List<GageRrStudy> studies = gageRrStudyRepository.findByEquipmentIdOrderByStudyDateDesc(eq.getId());
            if (!studies.isEmpty() && "UNACCEPTABLE".equalsIgnoreCase(studies.get(0).getStatus())) {
                throw new IllegalStateException("Gage R&R lockout: gauge " + eq.getAssetTag()
                        + " failed its latest Gage R&R study (%GRR "
                        + studies.get(0).getGrrPercentTolerance() + "%, UNACCEPTABLE).");
            }
        }
    }

    @Override
    @Transactional(readOnly = true)
    public CalibrationUsabilityDTO checkUsability(String assetTag) {
        String tag = assetTag == null ? "" : assetTag.trim();
        Equipment eq = equipmentRepository.findByAssetTag(tag).orElse(null);
        LocalDateTime nextDue = eq != null ? eq.getNextCalibrationDueAt() : null;
        try {
            assertUsableForMeasurement(tag);
            String warning = null;
            if (eq != null && gageRrStudyRepository != null) {
                List<GageRrStudy> studies = gageRrStudyRepository.findByEquipmentIdOrderByStudyDateDesc(eq.getId());
                if (!studies.isEmpty() && "MARGINAL".equalsIgnoreCase(studies.get(0).getStatus())) {
                    warning = "Warning: latest Gage R&R is MARGINAL ("
                            + studies.get(0).getGrrPercentTolerance() + "%).";
                }
            }
            return CalibrationUsabilityDTO.builder()
                    .assetTag(tag).usable(true).reason(warning).nextCalibrationDueAt(nextDue).build();
        } catch (IllegalArgumentException | IllegalStateException ex) {
            return CalibrationUsabilityDTO.builder()
                    .assetTag(tag).usable(false).reason(ex.getMessage()).nextCalibrationDueAt(nextDue).build();
        }
    }

    @Override
    @Transactional(readOnly = true)
    public OutOfToleranceImpactDTO getOutOfToleranceImpact(Long equipmentId) {
        return buildImpactReport(findEquipmentOrThrow(equipmentId), null);
    }

    @Override
    @Transactional(readOnly = true)
    public OutOfToleranceImpactDTO getOutOfToleranceImpactByAssetTag(String assetTag) {
        Equipment eq = equipmentRepository.findByAssetTag(assetTag.trim())
                .orElseThrow(() -> new ResourceNotFoundException("Equipment not found with asset tag: " + assetTag));
        return buildImpactReport(eq, null);
    }

    @Override
    @Transactional
    public GageRrResponseDTO recordGageRrStudy(Long equipmentId, GageRrRequestDTO dto, String conductedBy) {
        Equipment eq = findEquipmentOrThrow(equipmentId);
        if (dto.getToleranceWidth() == null || dto.getToleranceWidth().signum() <= 0) {
            throw new IllegalArgumentException("Tolerance width must be greater than zero.");
        }
        if (dto.getRepeatabilityEv() == null || dto.getRepeatabilityEv().signum() < 0
                || dto.getReproducibilityAv() == null || dto.getReproducibilityAv().signum() < 0) {
            throw new IllegalArgumentException("Repeatability (EV) and Reproducibility (AV) cannot be negative.");
        }
        if (dto.getPartVariationPv() != null && dto.getPartVariationPv().signum() < 0) {
            throw new IllegalArgumentException("Part variation (PV) cannot be negative.");
        }

        double ev = dto.getRepeatabilityEv().doubleValue();
        double av = dto.getReproducibilityAv().doubleValue();
        double grrVal = Math.sqrt((ev * ev) + (av * av));
        double tol = dto.getToleranceWidth().doubleValue();
        double pctTol = ((6.0 * grrVal) / tol) * 100.0;

        BigDecimal grrCombined = BigDecimal.valueOf(grrVal).setScale(4, RoundingMode.HALF_UP);
        BigDecimal grrPct = BigDecimal.valueOf(pctTol).setScale(2, RoundingMode.HALF_UP);
        BigDecimal maxColumnVal = new BigDecimal("999999.99");
        if (grrPct.compareTo(maxColumnVal) > 0) {
            grrPct = maxColumnVal;
        }

        Integer ndc = null;
        if (dto.getPartVariationPv() != null && grrVal > 0) {
            ndc = (int) Math.floor((1.41 * dto.getPartVariationPv().doubleValue()) / grrVal);
        }

        String status;
        if (grrPct.compareTo(new BigDecimal("10.00")) <= 0) {
            status = "ACCEPTABLE";
        } else if (grrPct.compareTo(new BigDecimal("30.00")) <= 0) {
            status = "MARGINAL";
        } else {
            status = "UNACCEPTABLE";
        }

        GageRrStudy saved = gageRrStudyRepository.save(GageRrStudy.builder()
                .equipment(eq)
                .conductedBy(conductedBy)
                .partCharacteristic(dto.getPartCharacteristic().trim())
                .toleranceWidth(dto.getToleranceWidth())
                .numOperators(dto.getNumOperators() != null ? dto.getNumOperators() : 3)
                .numParts(dto.getNumParts() != null ? dto.getNumParts() : 10)
                .numTrials(dto.getNumTrials() != null ? dto.getNumTrials() : 2)
                .repeatabilityEv(dto.getRepeatabilityEv())
                .reproducibilityAv(dto.getReproducibilityAv())
                .partVariationPv(dto.getPartVariationPv())
                .grrCombined(grrCombined)
                .grrPercentTolerance(grrPct)
                .ndc(ndc)
                .status(status)
                .remarks(blankToNull(dto.getRemarks()))
                .build());
        log.info("[MSA] Gage R&R recorded — assetTag={}, char={}, %GRR={}%, status={}",
                eq.getAssetTag(), saved.getPartCharacteristic(), grrPct, status);
        return toGageRrDTO(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<GageRrResponseDTO> getGageRrStudies(Long equipmentId) {
        findEquipmentOrThrow(equipmentId);
        return gageRrStudyRepository.findByEquipmentIdOrderByStudyDateDesc(equipmentId)
                .stream().map(this::toGageRrDTO).toList();
    }

    private String blankToNull(String val) {
        return val != null && !val.isBlank() ? val.trim() : null;
    }

    private GageRrResponseDTO toGageRrDTO(GageRrStudy s) {
        return GageRrResponseDTO.builder()
                .id(s.getId())
                .equipmentId(s.getEquipment().getId())
                .assetTag(s.getEquipment().getAssetTag())
                .studyDate(s.getStudyDate())
                .conductedBy(s.getConductedBy())
                .partCharacteristic(s.getPartCharacteristic())
                .toleranceWidth(s.getToleranceWidth())
                .numOperators(s.getNumOperators())
                .numParts(s.getNumParts())
                .numTrials(s.getNumTrials())
                .repeatabilityEv(s.getRepeatabilityEv())
                .reproducibilityAv(s.getReproducibilityAv())
                .partVariationPv(s.getPartVariationPv())
                .grrCombined(s.getGrrCombined())
                .grrPercentTolerance(s.getGrrPercentTolerance())
                .ndc(s.getNdc())
                .status(s.getStatus())
                .remarks(s.getRemarks())
                .createdAt(s.getCreatedAt())
                .build();
    }

    private OutOfToleranceImpactDTO buildImpactReport(Equipment eq, CalibrationRecord targetRecord) {
        List<CalibrationRecord> history = calibrationRecordRepository
                .findByEquipmentIdOrderByCalibratedAtDesc(eq.getId());

        CalibrationRecord failedCal = targetRecord;
        int failIdx = -1;
        if (failedCal != null) {
            for (int i = 0; i < history.size(); i++) {
                if (failedCal.getId() != null && failedCal.getId().equals(history.get(i).getId())) {
                    failIdx = i;
                    break;
                }
            }
        } else {
            for (int i = 0; i < history.size(); i++) {
                CalibrationRecord rec = history.get(i);
                if (rec.getResult() == CalibrationResult.FAIL || Boolean.FALSE.equals(rec.getAsFoundInTolerance())) {
                    failIdx = i;
                    failedCal = rec;
                    break;
                }
            }
        }
        if (failedCal == null) {
            throw new IllegalStateException(
                    "No FAIL or As-Found out-of-tolerance calibration record found for " + eq.getAssetTag() + ".");
        }

        // Walk backward (older records) to find the last PASS or in-tolerance ADJUSTED calibration before this failure
        LocalDateTime windowStart = null;
        for (int i = failIdx + 1; i < history.size(); i++) {
            CalibrationRecord prev = history.get(i);
            if (failedCal.getId() != null && failedCal.getId().equals(prev.getId())) {
                continue;
            }
            if (prev.getCalibratedAt() != null && failedCal.getCalibratedAt() != null
                    && prev.getCalibratedAt().isAfter(failedCal.getCalibratedAt())) {
                continue;
            }
            CalibrationResult r = prev.getResult();
            if (r == CalibrationResult.PASS || (r == CalibrationResult.ADJUSTED && !Boolean.FALSE.equals(prev.getAsLeftInTolerance()))) {
                windowStart = prev.getCalibratedAt();
                break;
            }
        }

        List<InspectionReport> inspections = windowStart != null
                ? inspectionRepository.findByEquipmentAssetTagIgnoreCaseAndInspectedAtAfterOrderByInspectedAtDesc(
                        eq.getAssetTag(), windowStart)
                : inspectionRepository.findByEquipmentAssetTagIgnoreCaseOrderByInspectedAtDesc(eq.getAssetTag());

        List<FaiRecord> fais = windowStart != null
                ? faiRecordRepository.findImpactedFaisAfter(eq.getAssetTag(), windowStart)
                : faiRecordRepository.findAllImpactedFais(eq.getAssetTag());

        return OutOfToleranceImpactDTO.builder()
                .equipmentId(eq.getId())
                .assetTag(eq.getAssetTag())
                .equipmentName(eq.getName())
                .equipmentStatus(eq.getStatus().name())
                .failedCalibrationId(failedCal.getId())
                .failedCalibratedAt(failedCal.getCalibratedAt())
                .failedPerformedBy(failedCal.getPerformedBy())
                .failedRemarks(failedCal.getRemarks())
                .windowStart(windowStart)
                .impactedInspections(inspections.stream()
                        .map(ir -> OutOfToleranceImpactDTO.ImpactedInspection.builder()
                                .id(ir.getId())
                                .partId(ir.getPartId())
                                .batchNumber(ir.getBatchNumber())
                                .decision(ir.getDecision().name())
                                .approvedQty(ir.getApprovedQty())
                                .rejectedQty(ir.getRejectedQty())
                                .inspectorName(ir.getInspectorName())
                                .inspectorUsername(ir.getInspectorUsername())
                                .inspectedAt(ir.getInspectedAt())
                                .build())
                        .toList())
                .impactedFais(fais.stream()
                        .map(f -> OutOfToleranceImpactDTO.ImpactedFai.builder()
                                .id(f.getId())
                                .faiNumber(f.getFaiNumber())
                                .partId(f.getPartId())
                                .partName(f.getPartName())
                                .skuCode(f.getSkuCode())
                                .batchNumber(f.getBatchNumber())
                                .overallResult(f.getOverallResult() != null ? f.getOverallResult().name() : null)
                                .inspectorName(f.getInspectorName())
                                .inspectorUsername(f.getInspectorUsername())
                                .performedAt(f.getPerformedAt())
                                .build())
                        .toList())
                .build();
    }

    // OOT used to be read-only (only visible if someone opened the impact report). Now a FAIL
    // actively pushes the suspect lots to inventory-service, which quarantines them behind an NCR.
    private void publishOutOfToleranceImpact(Equipment equipment, CalibrationRecord savedRecord) {
        try {
            OutOfToleranceImpactDTO impact = buildImpactReport(equipment, savedRecord);
            java.util.Map<String, CalibrationOotEvent.AffectedLot> lots = new java.util.LinkedHashMap<>();
            for (OutOfToleranceImpactDTO.ImpactedInspection ir : impact.getImpactedInspections()) {
                if (ir.getPartId() == null || ir.getBatchNumber() == null) continue;
                lots.putIfAbsent(ir.getPartId() + "|" + ir.getBatchNumber(), CalibrationOotEvent.AffectedLot.builder()
                        .partId(ir.getPartId()).batchNumber(ir.getBatchNumber())
                        .sourceRef("INSPECTION#" + ir.getId()).build());
            }
            for (OutOfToleranceImpactDTO.ImpactedFai f : impact.getImpactedFais()) {
                if (f.getPartId() == null || f.getBatchNumber() == null) continue;
                lots.putIfAbsent(f.getPartId() + "|" + f.getBatchNumber(), CalibrationOotEvent.AffectedLot.builder()
                        .partId(f.getPartId()).partName(f.getPartName()).batchNumber(f.getBatchNumber())
                        .sourceRef(f.getFaiNumber()).build());
            }
            if (lots.isEmpty()) {
                log.info("[OOT] {} failed calibration — no lots measured with it in the suspect window",
                        equipment.getAssetTag());
                return;
            }
            CalibrationOotEvent event = CalibrationOotEvent.builder()
                    .assetTag(equipment.getAssetTag())
                    .equipmentName(equipment.getName())
                    .failedCalibrationId(impact.getFailedCalibrationId())
                    .failedCalibratedAt(impact.getFailedCalibratedAt())
                    .windowStart(impact.getWindowStart())
                    .remarks(impact.getFailedRemarks())
                    .affectedLots(new java.util.ArrayList<>(lots.values()))
                    .build();
            // Publish only after the FAIL record commits, so inventory never quarantines on a rolled-back calibration.
            if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
                org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                        new org.springframework.transaction.support.TransactionSynchronization() {
                            @Override
                            public void afterCommit() {
                                calibrationProducer.publishOutOfTolerance(event);
                            }
                        });
            } else {
                calibrationProducer.publishOutOfTolerance(event);
            }
        } catch (Exception ex) {
            log.error("[OOT] Could not publish impact for {}: {}", equipment.getAssetTag(), ex.getMessage());
        }
    }

    private Equipment findEquipmentOrThrow(Long id) {
        return equipmentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Equipment not found with ID: " + id));
    }

    private EquipmentResponseDTO toEquipmentDTO(Equipment e) {
        boolean overdue = e.getNextCalibrationDueAt() != null && e.getNextCalibrationDueAt().isBefore(LocalDateTime.now());
        return EquipmentResponseDTO.builder()
                .id(e.getId())
                .assetTag(e.getAssetTag())
                .name(e.getName())
                .equipmentType(e.getEquipmentType().name())
                .manufacturer(e.getManufacturer())
                .modelNumber(e.getModelNumber())
                .location(e.getLocation())
                .calibrationFrequencyDays(e.getCalibrationFrequencyDays())
                .status(e.getStatus().name())
                .lastCalibratedAt(e.getLastCalibratedAt())
                .nextCalibrationDueAt(e.getNextCalibrationDueAt())
                .overdue(overdue)
                .createdAt(e.getCreatedAt())
                .build();
    }

    private CalibrationRecordResponseDTO toRecordDTO(CalibrationRecord r) {
        return CalibrationRecordResponseDTO.builder()
                .id(r.getId())
                .equipmentId(r.getEquipment().getId())
                .assetTag(r.getEquipment().getAssetTag())
                .calibratedAt(r.getCalibratedAt())
                .performedBy(r.getPerformedBy())
                .performedByUsername(r.getPerformedByUsername())
                .certificateNumber(r.getCertificateNumber())
                .result(r.getResult().name())
                .remarks(r.getRemarks())
                .nextDueAt(r.getNextDueAt())
                .iso17025LabAccreditation(r.getIso17025LabAccreditation())
                .referenceStandardId(r.getReferenceStandardId())
                .measurementUncertainty(r.getMeasurementUncertainty())
                .nominalReference(r.getNominalReference())
                .toleranceLimit(r.getToleranceLimit())
                .asFoundReading(r.getAsFoundReading())
                .asLeftReading(r.getAsLeftReading())
                .asFoundInTolerance(r.getAsFoundInTolerance())
                .asLeftInTolerance(r.getAsLeftInTolerance())
                .createdAt(r.getCreatedAt())
                .build();
    }
}
