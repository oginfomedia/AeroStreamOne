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
import com.aerospace.common.numbering.DocumentSequenceService;
import com.aerospace.qa_service.service.FaiService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Slf4j
public class FaiServiceImpl implements FaiService {

    private final FaiRecordRepository faiRecordRepository;
    private final DocumentSequenceService documentSequenceService;
    private final com.aerospace.qa_service.event.producer.QAProducer qaProducer;

    @Override
    @Transactional
    public void autoQueueIfFirstArticle(Long partId, String partName, String skuCode) {
        if (faiRecordRepository.existsByPartId(partId)) {
            return; // already has an FAI (pending or complete) — nothing to do
        }
        FaiRecord record = FaiRecord.builder()
                .faiNumber(documentSequenceService.generate("FAI"))
                .partId(partId)
                .partName(partName)
                .skuCode(skuCode)
                .status(FaiStatus.PENDING)
                .build();
        faiRecordRepository.save(record);
        log.info("[FAI] Auto-queued {} for first article of partId={} ({})",
                record.getFaiNumber(), partId, partName);
    }

    @Override
    @Transactional
    public FaiResponseDTO createManual(FaiCreateRequestDTO dto) {
        if (faiRecordRepository.existsByPartId(dto.getPartId())) {
            throw new IllegalStateException("An FAI already exists for this part.");
        }
        FaiRecord record = FaiRecord.builder()
                .faiNumber(documentSequenceService.generate("FAI"))
                .partId(dto.getPartId())
                .partName(dto.getPartName())
                .skuCode(dto.getSkuCode())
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
        record.setPartRevision(dto.getPartRevision());
        record.setMaterialCertRef(dto.getMaterialCertRef());
        record.setInspectorName(dto.getInspectorName());
        record.setInspectorUsername(dto.getInspectorUsername());
        if (record.getInspectorUsername() == null) {
            throw new IllegalStateException("Cannot sign FAI: no authenticated inspector.");
        }
        record.setEquipmentAssetTag(dto.getEquipmentAssetTag());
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
        StringBuilder sb = new StringBuilder(512);
        put(sb, "v", "2");
        put(sb, "id", r.getId());
        put(sb, "faiNumber", r.getFaiNumber());
        put(sb, "partId", r.getPartId());
        put(sb, "partName", r.getPartName());
        put(sb, "sku", r.getSkuCode());
        put(sb, "rev", r.getPartRevision());
        put(sb, "batch", r.getBatchNumber());
        put(sb, "po", r.getPoNumber());
        put(sb, "reason", r.getFaiReason());
        put(sb, "drawing", r.getDrawingNumber());
        put(sb, "parentAsm", r.getParentAssemblyPartNo());
        put(sb, "faiType", r.getFaiType());
        put(sb, "rawMat", r.getRawMaterialSpec());
        put(sb, "matCert", r.getMaterialCertRef());
        put(sb, "spProc", r.getSpecialProcessRef());
        put(sb, "spProcCert", r.getSpecialProcessCertRef());
        put(sb, "funcTest", r.getFunctionalTestRef());
        put(sb, "equip", r.getEquipmentAssetTag());
        put(sb, "inspUser", r.getInspectorUsername());
        put(sb, "inspName", r.getInspectorName());
        put(sb, "result", r.getOverallResult());
        put(sb, "performedAt", r.getPerformedAt());
        put(sb, "remarks", r.getRemarks());

        // Sort a COPY by charNo so the hash never depends on list/DB return order.
        List<FaiCharacteristic> rows = new ArrayList<>(r.getCharacteristics());
        rows.sort(Comparator.comparing(FaiCharacteristic::getCharNo,
                Comparator.nullsLast(Comparator.naturalOrder())));
        put(sb, "rows", rows.size());
        for (FaiCharacteristic c : rows) {
            put(sb, "c.no", c.getCharNo());
            put(sb, "c.loc", c.getBalloonLocation());
            put(sb, "c.desc", c.getDescription());
            put(sb, "c.req", c.getRequirement());
            put(sb, "c.meas", c.getMeasuredResult());
            put(sb, "c.tool", c.getCmmToolUsed());
            put(sb, "c.res", c.getResult());
            put(sb, "c.rmk", c.getRemarks());
        }
        return sha256Hex(sb.toString());
    }

    // Length-prefixed "key=len:value;" so no value can fake a field boundary.
    // null is written as "key=-1;" and empty as "key=0:;", so null != "".
    private static void put(StringBuilder sb, String key, Object value) {
        sb.append(key).append('=');
        if (value == null) {
            sb.append("-1;");
            return;
        }
        String s = value.toString();
        sb.append(s.length()).append(':').append(s).append(';');
    }

    private static String sha256Hex(String payload) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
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
        String expected = computeSignatureHashV2(r);
        // Constant-time compare
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                                     r.getSignatureHash().getBytes(StandardCharsets.UTF_8));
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
