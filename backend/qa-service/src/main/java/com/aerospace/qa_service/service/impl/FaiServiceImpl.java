package com.aerospace.qa_service.service.impl;

import com.aerospace.qa_service.dto.FaiCharacteristicDTO;
import com.aerospace.qa_service.dto.FaiCreateRequestDTO;
import com.aerospace.qa_service.dto.FaiPerformRequestDTO;
import com.aerospace.qa_service.dto.FaiResponseDTO;
import com.aerospace.qa_service.entity.CharacteristicResult;
import com.aerospace.qa_service.entity.FaiCharacteristic;
import com.aerospace.qa_service.entity.FaiReason;
import com.aerospace.qa_service.entity.FaiRecord;
import com.aerospace.qa_service.entity.FaiResult;
import com.aerospace.qa_service.entity.FaiStatus;
import com.aerospace.qa_service.exception.ResourceNotFoundException;
import com.aerospace.qa_service.repository.FaiRecordRepository;
import com.aerospace.qa_service.security.SignaturePayload;
import com.aerospace.common.numbering.DocumentSequenceService;
import com.aerospace.qa_service.service.CalibrationService;
import com.aerospace.qa_service.service.FaiService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Slf4j
public class FaiServiceImpl implements FaiService {

    private final FaiRecordRepository faiRecordRepository;
    private final DocumentSequenceService documentSequenceService;
    private final com.aerospace.qa_service.event.producer.QAProducer qaProducer;
    private final CalibrationService calibrationService;

    @Override
    @Transactional
    public void autoQueueIfFirstArticle(Long partId, String partName, String skuCode,
                                        String batchNumber, String poNumber, String partRevision) {
        if (faiRecordRepository.existsByPartId(partId)) {
            return; // already has an FAI (pending or complete) — nothing to do
        }
        FaiRecord record = FaiRecord.builder()
                .faiNumber(documentSequenceService.generate("FAI"))
                .partId(partId)
                .partName(partName)
                .skuCode(skuCode)
                .batchNumber(batchNumber)
                .poNumber(poNumber)
                // Stamp the revision so the per-revision duplicate check in createManual sees this
                // FAI (a null revision let a second FAI be opened for the same part and revision).
                .partRevision(normalizeRevision(partRevision))
                .faiType("FULL")
                .faiReason(FaiReason.NEW_PART)
                .status(FaiStatus.PENDING)
                .build();
        faiRecordRepository.save(record);
        log.info("[FAI] Auto-queued {} for first article of partId={} ({})",
                record.getFaiNumber(), partId, partName);
    }

    // Part revisions default to "A" (inventory V7 migration), so a missing revision means "A".
    private static String normalizeRevision(String raw) {
        return raw != null && !raw.isBlank() ? raw.trim().toUpperCase() : "A";
    }

    @Override
    @Transactional
    public FaiResponseDTO createManual(FaiCreateRequestDTO dto) {
        String rev = normalizeRevision(dto.getPartRevision());

        // Allow revision-based Delta/Re-FAI (AS9102 §4.4), blocking duplicate FAI only within the same revision
        if (faiRecordRepository.existsByPartIdAndPartRevisionIgnoreCase(dto.getPartId(), rev)
                || ("A".equals(rev) && faiRecordRepository.existsByPartIdWithoutRevision(dto.getPartId()))) {
            throw new IllegalStateException(
                    "An FAI already exists for this part at revision " + rev + ".");
        }

        boolean isDelta = faiRecordRepository.existsByPartId(dto.getPartId());
        String faiType = (dto.getFaiType() != null && !dto.getFaiType().isBlank())
                ? dto.getFaiType().trim().toUpperCase()
                : (isDelta ? "PARTIAL" : "FULL");
        if (!"FULL".equals(faiType) && !"PARTIAL".equals(faiType)) {
            throw new IllegalArgumentException("FAI type must be FULL or PARTIAL.");
        }

        FaiRecord record = FaiRecord.builder()
                .faiNumber(documentSequenceService.generate("FAI"))
                .partId(dto.getPartId())
                .partName(dto.getPartName())
                .skuCode(dto.getSkuCode())
                .partRevision(rev)
                .drawingNumber(dto.getDrawingNumber())
                .faiType(faiType)
                .faiReason(dto.getFaiReason() != null ? dto.getFaiReason()
                        : (isDelta ? FaiReason.DESIGN_CHANGE : FaiReason.NEW_PART))
                .status(FaiStatus.PENDING)
                .build();
        return toDTO(faiRecordRepository.save(record));
    }

    @Override
    public List<FaiResponseDTO> getPendingQueue() {
        List<FaiRecord> pending = faiRecordRepository.findByStatusOrderByCreatedAtDesc(FaiStatus.PENDING);
        List<FaiRecord> inProgress = faiRecordRepository.findByStatusOrderByCreatedAtDesc(FaiStatus.IN_PROGRESS);
        List<FaiRecord> all = new ArrayList<>(pending);
        all.addAll(inProgress);
        return all.stream().map(this::toDTO).toList();
    }

    @Override
    public FaiResponseDTO getById(Long id) {
        return toDTO(findOrThrow(id));
    }

    @Override
    public List<FaiResponseDTO> getByPartId(Long partId) {
        return faiRecordRepository.findByPartIdOrderByCreatedAtDesc(partId)
                .stream().map(this::toDTO).toList();
    }

    @Override
    @Transactional
    public FaiResponseDTO performFai(Long id, FaiPerformRequestDTO dto) {
        FaiRecord record = findOrThrow(id);
        if (record.getStatus() == FaiStatus.COMPLETE) {
            throw new IllegalStateException("FAI " + record.getFaiNumber() + " has already been completed.");
        }

        record.setBatchNumber(dto.getBatchNumber());
        // The revision an FAI was opened for is fixed: overwriting it with free text (or blank)
        // broke the one-FAI-per-revision rule. Only a legacy FAI with no revision takes it from the form.
        String submittedRev = dto.getPartRevision() != null && !dto.getPartRevision().isBlank()
                ? dto.getPartRevision().trim().toUpperCase() : null;
        if (record.getPartRevision() != null && !record.getPartRevision().isBlank()) {
            if (submittedRev != null && !submittedRev.equalsIgnoreCase(record.getPartRevision().trim())) {
                throw new IllegalArgumentException("FAI " + record.getFaiNumber() + " was opened for revision "
                        + record.getPartRevision() + ". To inspect revision " + submittedRev
                        + ", open a new FAI for that revision.");
            }
        } else {
            if (submittedRev == null) {
                throw new IllegalArgumentException("Part revision is required to sign this FAI.");
            }
            record.setPartRevision(submittedRev);
        }
        record.setMaterialCertRef(dto.getMaterialCertRef());
        record.setInspectorName(dto.getInspectorName());
        record.setInspectorUsername(dto.getInspectorUsername());
        if (record.getInspectorUsername() == null) {
            throw new IllegalStateException("Cannot sign FAI: no authenticated inspector.");
        }
        // AS9100 §7.1.5: an FAI is a measurement record — at least one calibrated gauge must be
        // traceable, either on the header or on a characteristic row. Previously a blank tag
        // skipped the lockout entirely, so an FAI could be signed with no gauge at all and
        // would never show up in an out-of-tolerance impact search.
        boolean rowGaugeGiven = dto.getCharacteristics() != null && dto.getCharacteristics().stream()
                .anyMatch(c -> c.getCmmToolUsed() != null && !c.getCmmToolUsed().isBlank());
        if (dto.getEquipmentAssetTag() != null && !dto.getEquipmentAssetTag().isBlank()) {
            calibrationService.assertUsableForMeasurement(dto.getEquipmentAssetTag());
            record.setEquipmentAssetTag(dto.getEquipmentAssetTag().trim());
        } else if (rowGaugeGiven) {
            record.setEquipmentAssetTag(null);
        } else {
            throw new IllegalArgumentException("A calibrated gauge / CMM asset tag is required: enter it on the "
                    + "FAI header or on at least one characteristic row.");
        }
        record.setDrawingNumber(dto.getDrawingNumber());
        record.setParentAssemblyPartNo(dto.getParentAssemblyPartNo());
        record.setFaiType(dto.getFaiType() != null && !dto.getFaiType().isBlank() ? dto.getFaiType() : "FULL");
        record.setPoNumber(dto.getPoNumber());
        record.setFaiReason(parseFaiReason(dto.getFaiReason()));
        record.setRawMaterialSpec(dto.getRawMaterialSpec());
        record.setSpecialProcessRef(dto.getSpecialProcessRef());
        record.setSpecialProcessCertRef(dto.getSpecialProcessCertRef());
        record.setFunctionalTestRef(dto.getFunctionalTestRef());
        record.setRemarks(dto.getRemarks());
        record.setOverallResult(FaiResult.valueOf(dto.getOverallResult()));
        // Postgres timestamp(6) keeps microseconds; Java's now() can carry nanoseconds.
        // Without truncation the hash computed now would differ from one recomputed after reload.
        record.setPerformedAt(LocalDateTime.now().truncatedTo(ChronoUnit.MICROS));
        record.setStatus(FaiStatus.COMPLETE);

        Set<Integer> seenCharNos = new HashSet<>();
        for (FaiCharacteristicDTO c : dto.getCharacteristics()) {
            if (c.getCharNo() == null) {
                throw new IllegalArgumentException("Every characteristic needs a balloon number (Char #).");
            }
            if (!seenCharNos.add(c.getCharNo())) {
                throw new IllegalArgumentException("Duplicate balloon number " + c.getCharNo() + " — each Char # must be unique.");
            }
            // Any gauge named on a row must be a registered, in-calibration asset —
            // free text would bypass the AS9100 §7.1.5 lockout. Blank = visual check.
            if (c.getCmmToolUsed() != null && !c.getCmmToolUsed().isBlank()) {
                calibrationService.assertUsableForMeasurement(c.getCmmToolUsed());
            }
        }

        record.getCharacteristics().clear();
        for (FaiCharacteristicDTO c : dto.getCharacteristics()) {
            record.getCharacteristics().add(FaiCharacteristic.builder()
                    .faiRecord(record)
                    .charNo(c.getCharNo())
                    .balloonLocation(c.getBalloonLocation())
                    .cmmToolUsed(c.getCmmToolUsed())
                    .description(c.getDescription())
                    .requirement(c.getRequirement())
                    .measuredResult(c.getMeasuredResult())
                    .result(c.getResult() != null ? CharacteristicResult.valueOf(c.getResult()) : null)
                    .remarks(c.getRemarks())
                    .build());
        }

        record.setSignatureVersion(CURRENT_SIGNATURE_VERSION);
        record.setSignatureHash(computeSignatureHashV2(record));

        FaiRecord saved = faiRecordRepository.save(record);
        log.info("[FAI] {} completed — result: {}, characteristics: {}",
                saved.getFaiNumber(), saved.getOverallResult(), saved.getCharacteristics().size());

        // Publish FAI completion event to Kafka
        try {
            qaProducer.publishFaiResult(com.aerospace.qa_service.event.FaiResultEvent.builder()
                    .id(saved.getId())
                    .faiNumber(saved.getFaiNumber())
                    .partId(saved.getPartId())
                    .partName(saved.getPartName())
                    .skuCode(saved.getSkuCode())
                    .batchNumber(saved.getBatchNumber())
                    .partRevision(saved.getPartRevision())
                    .overallResult(saved.getOverallResult().name())
                    .inspectorName(saved.getInspectorName())
                    .equipmentAssetTag(saved.getEquipmentAssetTag())
                    .remarks(saved.getRemarks())
                    .performedAt(saved.getPerformedAt())
                    .build());
        } catch (Exception ex) {
            log.warn("[FAI] Failed to publish FAI completion event: {}", ex.getMessage());
        }

        return toDTO(saved);
    }

    private FaiRecord findOrThrow(Long id) {
        return faiRecordRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("FAI record not found: " + id));
    }

    private FaiReason parseFaiReason(String value) {
        try {
            return FaiReason.valueOf(value.trim());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new IllegalArgumentException("Invalid FAI reason: " + value);
        }
    }

    static final int CURRENT_SIGNATURE_VERSION = 2;

    // v2 — covers every Form 1/2/3 field and every characteristic row.
    String computeSignatureHashV2(FaiRecord r) {
        SignaturePayload p = new SignaturePayload();
        p.put("v", "2");
        p.put("id", r.getId());
        p.put("faiNumber", r.getFaiNumber());
        p.put("partId", r.getPartId());
        p.put("partName", r.getPartName());
        p.put("sku", r.getSkuCode());
        p.put("rev", r.getPartRevision());
        p.put("batch", r.getBatchNumber());
        p.put("po", r.getPoNumber());
        p.put("reason", r.getFaiReason());
        p.put("drawing", r.getDrawingNumber());
        p.put("parentAsm", r.getParentAssemblyPartNo());
        p.put("faiType", r.getFaiType());
        p.put("rawMat", r.getRawMaterialSpec());
        p.put("matCert", r.getMaterialCertRef());
        p.put("spProc", r.getSpecialProcessRef());
        p.put("spProcCert", r.getSpecialProcessCertRef());
        p.put("funcTest", r.getFunctionalTestRef());
        p.put("equip", r.getEquipmentAssetTag());
        p.put("inspUser", r.getInspectorUsername());
        p.put("inspName", r.getInspectorName());
        p.put("result", r.getOverallResult());
        p.put("performedAt", r.getPerformedAt());
        p.put("remarks", r.getRemarks());

        // Sort a COPY by charNo so the hash never depends on list/DB return order.
        List<FaiCharacteristic> rows = new ArrayList<>(r.getCharacteristics());
        rows.sort(Comparator.comparing(FaiCharacteristic::getCharNo,
                Comparator.nullsLast(Comparator.naturalOrder())));
        p.put("rows", rows.size());
        for (FaiCharacteristic c : rows) {
            p.put("c.no", c.getCharNo());
            p.put("c.loc", c.getBalloonLocation());
            p.put("c.desc", c.getDescription());
            p.put("c.req", c.getRequirement());
            p.put("c.meas", c.getMeasuredResult());
            p.put("c.tool", c.getCmmToolUsed());
            p.put("c.res", c.getResult());
            p.put("c.rmk", c.getRemarks());
        }
        return p.sha256Hex();
    }

    // Returns null for legacy v1 records: they hashed LocalDateTime.now() with up to
    // nanosecond precision, but Postgres timestamp(6) keeps only microseconds, so the
    // original timestamp string can't be rebuilt after reload. Recomputing would report
    // INVALID for records nobody touched, so v1 is reported as "cannot be re-verified".
    private Boolean isSignatureValid(FaiRecord r) {
        if (r.getSignatureVersion() == null || r.getSignatureVersion() < CURRENT_SIGNATURE_VERSION) {
            return null;
        }
        if (r.getSignatureHash() == null) return false;
        return SignaturePayload.matches(computeSignatureHashV2(r), r.getSignatureHash());
    }

    @Override
    @Transactional(readOnly = true)
    public FaiResponseDTO verifySignature(Long id) {
        FaiRecord r = findOrThrow(id);
        if (r.getStatus() != FaiStatus.COMPLETE) {
            throw new IllegalStateException("FAI " + r.getFaiNumber() + " is not completed, so it has no signature.");
        }
        FaiResponseDTO dto = toDTO(r);
        dto.setSignatureValid(isSignatureValid(r));
        return dto;
    }

    private FaiResponseDTO toDTO(FaiRecord r) {
        List<FaiCharacteristicDTO> characteristics = r.getCharacteristics().stream()
                .map(c -> FaiCharacteristicDTO.builder()
                        .charNo(c.getCharNo())
                        .balloonLocation(c.getBalloonLocation())
                        .cmmToolUsed(c.getCmmToolUsed())
                        .description(c.getDescription())
                        .requirement(c.getRequirement())
                        .measuredResult(c.getMeasuredResult())
                        .result(c.getResult() != null ? c.getResult().name() : null)
                        .remarks(c.getRemarks())
                        .build())
                .toList();

        return FaiResponseDTO.builder()
                .id(r.getId())
                .faiNumber(r.getFaiNumber())
                .partId(r.getPartId())
                .partName(r.getPartName())
                .skuCode(r.getSkuCode())
                .partRevision(r.getPartRevision())
                .batchNumber(r.getBatchNumber())
                .status(r.getStatus().name())
                .overallResult(r.getOverallResult() != null ? r.getOverallResult().name() : null)
                .materialCertRef(r.getMaterialCertRef())
                .inspectorName(r.getInspectorName())
                .inspectorUsername(r.getInspectorUsername())
                .equipmentAssetTag(r.getEquipmentAssetTag())
                .drawingNumber(r.getDrawingNumber())
                .parentAssemblyPartNo(r.getParentAssemblyPartNo())
                .faiType(r.getFaiType())
                .poNumber(r.getPoNumber())
                .faiReason(r.getFaiReason() != null ? r.getFaiReason().name() : null)
                .rawMaterialSpec(r.getRawMaterialSpec())
                .specialProcessRef(r.getSpecialProcessRef())
                .specialProcessCertRef(r.getSpecialProcessCertRef())
                .functionalTestRef(r.getFunctionalTestRef())
                .performedAt(r.getPerformedAt())
                .remarks(r.getRemarks())
                .signatureHash(r.getSignatureHash())
                .signatureVersion(r.getSignatureVersion())
                .createdAt(r.getCreatedAt())
                .characteristics(characteristics)
                .build();
    }
}
