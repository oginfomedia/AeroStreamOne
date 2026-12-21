package com.aerospace.inventory_service.service.impl;

import com.aerospace.inventory_service.dto.CapaEffectivenessRequest;
import com.aerospace.inventory_service.dto.CapaHistoryDTO;
import com.aerospace.inventory_service.dto.CapaOpenRequest;
import com.aerospace.inventory_service.dto.CapaResponse;
import com.aerospace.inventory_service.dto.CapaTransitionRequest;
import com.aerospace.inventory_service.entity.CapaHistory;
import com.aerospace.inventory_service.entity.CapaRecord;
import com.aerospace.inventory_service.entity.CapaStatus;
import com.aerospace.inventory_service.entity.CapaType;
import com.aerospace.inventory_service.entity.NonConformanceReport;
import com.aerospace.inventory_service.exception.ResourceNotFoundException;
import com.aerospace.inventory_service.repository.CapaHistoryRepository;
import com.aerospace.inventory_service.repository.CapaRepository;
import com.aerospace.inventory_service.repository.NcrRepository;
import com.aerospace.inventory_service.security.SignaturePayload;
import com.aerospace.inventory_service.service.CapaService;
import com.aerospace.common.numbering.DocumentSequenceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.temporal.ChronoUnit;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class CapaServiceImpl implements CapaService {

    private static final List<CapaStatus> TERMINAL = List.of(CapaStatus.CLOSED, CapaStatus.REJECTED);
    private static final int CURRENT_SIGNATURE_VERSION = 2;

    private final CapaRepository capaRepository;
    private final CapaHistoryRepository historyRepository;
    private final NcrRepository ncrRepository;
    private final DocumentSequenceService documentSequenceService;
    private final com.aerospace.inventory_service.event.producer.InventoryProducer inventoryProducer;

    @Override
    @Transactional
    public CapaResponse openCapa(Long ncrId, CapaOpenRequest request) {
        NonConformanceReport ncr = ncrRepository.findById(ncrId)
                .orElseThrow(() -> new ResourceNotFoundException("NCR not found: " + ncrId));

        boolean hasActive = capaRepository.findByNcrIdOrderByCreatedAtDesc(ncrId).stream()
                .anyMatch(c -> !TERMINAL.contains(c.getStatus()));
        if (hasActive) {
            throw new IllegalStateException("An active CAPA already exists for NCR " + ncr.getNcrNumber() + ".");
        }

        CapaRecord capa = CapaRecord.builder()
                .capaNumber(documentSequenceService.generate("CAPA"))
                .ncr(ncr)
                .title(request.getTitle() != null && !request.getTitle().isBlank()
                        ? request.getTitle().trim()
                        : ("NCR " + ncr.getNcrNumber() + " — " + ncr.getPartName()))
                .sourceType("NCR")
                .sourceRef(ncr.getNcrNumber())
                .capaType(CapaType.valueOf(request.getCapaType()))
                .status(CapaStatus.OPEN)
                .ownerName(request.getOwnerName())
                .targetCloseDate(request.getTargetCloseDate())
                .effectivenessDueDate(request.getEffectivenessDueDate())
                .effectivenessStatus("PENDING")
                .createdBy(request.getCreatedBy())
                .build();
        CapaRecord saved = capaRepository.save(capa);

        appendHistory(saved, null, CapaStatus.OPEN, request.getCreatedBy(), request.getRemarks());
        log.info("[CAPA] {} opened against NCR {}", saved.getCapaNumber(), ncr.getNcrNumber());
        return toDTO(saved);
    }

    private static final java.util.Set<String> ALLOWED_SOURCE_TYPES =
            java.util.Set.of("STANDALONE", "AUDIT_FINDING", "NCR");

    @Override
    @Transactional
    public CapaResponse openStandaloneCapa(CapaOpenRequest request) {
        if (request.getTitle() == null || request.getTitle().isBlank()) {
            throw new IllegalArgumentException("Title / problem statement is required for a standalone CAPA.");
        }
        String trimmedTitle = request.getTitle().trim();
        if (trimmedTitle.length() > 250) {
            throw new IllegalArgumentException("CAPA title must be at most 250 characters (got " + trimmedTitle.length() + ").");
        }
        String srcType = request.getSourceType() != null && !request.getSourceType().isBlank()
                ? request.getSourceType().trim().toUpperCase()
                : "STANDALONE";
        if (!ALLOWED_SOURCE_TYPES.contains(srcType)) {
            throw new IllegalArgumentException("Invalid CAPA sourceType '" + request.getSourceType()
                    + "'. Allowed: STANDALONE, AUDIT_FINDING, NCR.");
        }

        CapaRecord capa = CapaRecord.builder()
                .capaNumber(documentSequenceService.generate("CAPA"))
                .ncr(null)
                .title(trimmedTitle)
                .sourceType(srcType)
                .sourceRef(request.getSourceRef() != null && !request.getSourceRef().isBlank()
                        ? request.getSourceRef().trim() : null)
                .auditFindingId(request.getAuditFindingId())
                .capaType(CapaType.valueOf(request.getCapaType()))
                .status(CapaStatus.OPEN)
                .ownerName(request.getOwnerName())
                .targetCloseDate(request.getTargetCloseDate())
                .effectivenessDueDate(request.getEffectivenessDueDate())
                .effectivenessStatus("PENDING")
                .createdBy(request.getCreatedBy())
                .build();
        CapaRecord saved = capaRepository.save(capa);

        appendHistory(saved, null, CapaStatus.OPEN, request.getCreatedBy(),
                request.getRemarks() != null ? request.getRemarks() : "Opened (" + srcType + ")");
        log.info("[CAPA] {} opened standalone — source={}, title={}",
                saved.getCapaNumber(), srcType, saved.getTitle());
        return toDTO(saved);
    }

    @Override
    @Transactional
    public CapaResponse logRootCause(Long id, CapaTransitionRequest request) {
        if (request.getRootCause() == null || request.getRootCause().isBlank()) {
            throw new IllegalArgumentException("Root cause is required for this stage.");
        }
        CapaRecord capa = transition(id, CapaStatus.OPEN, CapaStatus.ROOT_CAUSE_LOGGED, request);
        capa.setRootCause(request.getRootCause());
        return toDTO(capaRepository.save(capa));
    }

    @Override
    @Transactional
    public CapaResponse planActions(Long id, CapaTransitionRequest request) {
        if (request.getCorrectiveAction() == null || request.getCorrectiveAction().isBlank()) {
            throw new IllegalArgumentException("Corrective action is required for this stage.");
        }
        CapaRecord capa = transition(id, CapaStatus.ROOT_CAUSE_LOGGED, CapaStatus.ACTION_PLANNED, request);
        capa.setCorrectiveAction(request.getCorrectiveAction());
        capa.setPreventiveAction(request.getPreventiveAction());
        return toDTO(capaRepository.save(capa));
    }

    @Override
    @Transactional
    public CapaResponse startImplementation(Long id, CapaTransitionRequest request) {
        CapaRecord capa = transition(id, CapaStatus.ACTION_PLANNED, CapaStatus.IN_PROGRESS, request);
        return toDTO(capaRepository.save(capa));
    }

    @Override
    @Transactional
    public CapaResponse submitForVerification(Long id, CapaTransitionRequest request) {
        CapaRecord capa = transition(id, CapaStatus.IN_PROGRESS, CapaStatus.PENDING_VERIFICATION, request);
        return toDTO(capaRepository.save(capa));
    }

    @Override
    @Transactional
    public CapaResponse verifyAndClose(Long id, CapaTransitionRequest request) {
        if (request.getVerificationRemarks() == null || request.getVerificationRemarks().isBlank()) {
            throw new IllegalArgumentException("Verification remarks are required to close a CAPA.");
        }
        if (request.getActorUsername() == null || request.getActorUsername().isBlank()) {
            throw new IllegalStateException("No authenticated signer on this request.");
        }
        CapaRecord capa = transition(id, CapaStatus.PENDING_VERIFICATION, CapaStatus.CLOSED, request);
        // Truncated to micros = what Postgres timestamp(6) stores, so the hash can be re-computed later.
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.MICROS);
        capa.setVerificationRemarks(request.getVerificationRemarks());
        capa.setVerifiedBy(request.getActor());
        capa.setVerifiedByUsername(request.getActorUsername());
        capa.setVerifiedAt(now);
        capa.setClosedAt(now);
        if (capa.getEffectivenessDueDate() == null) {
            capa.setEffectivenessDueDate(now.plusDays(30));
        }
        if (capa.getEffectivenessStatus() == null) {
            capa.setEffectivenessStatus("PENDING");
        }
        capa.setClosureSignatureHash(closureHash(capa));
        capa.setSignatureVersion(CURRENT_SIGNATURE_VERSION);
        return toDTO(capaRepository.save(capa));
    }

    @Override
    @Transactional
    public CapaResponse recordEffectivenessCheck(Long id, CapaEffectivenessRequest request, String checkedBy) {
        CapaRecord capa = findOrThrow(id);
        if (capa.getStatus() != CapaStatus.CLOSED) {
            throw new IllegalStateException("Effectiveness checks can only be recorded on CLOSED CAPAs.");
        }
        if (capa.getEffectivenessStatus() != null && !"PENDING".equalsIgnoreCase(capa.getEffectivenessStatus())) {
            throw new IllegalStateException("Effectiveness check was already recorded as "
                    + capa.getEffectivenessStatus() + " and cannot be overwritten.");
        }
        String notes = request.getNotes() != null ? request.getNotes().trim() : "";
        boolean isEffective = Boolean.TRUE.equals(request.getEffective());
        String effStatus = isEffective ? "EFFECTIVE" : "INEFFECTIVE";
        capa.setEffectivenessStatus(effStatus);
        capa.setEffectivenessNotes(notes);
        capa.setEffectivenessCheckedBy(checkedBy);
        capa.setEffectivenessCheckedAt(LocalDateTime.now().truncatedTo(ChronoUnit.MICROS));
        if (!isEffective) {
            capa.setStatus(CapaStatus.IN_PROGRESS);
        }
        CapaRecord saved = capaRepository.save(capa);
        appendHistory(saved, CapaStatus.CLOSED, saved.getStatus(), checkedBy,
                "[EFFECTIVENESS " + effStatus + (isEffective ? "" : " — CAPA REOPENED") + "] " + notes);
        log.info("[CAPA] Effectiveness check recorded — capa={}, status={}, by={}",
                saved.getCapaNumber(), effStatus, checkedBy);
        return toDTO(saved);
    }

    @Override
    @Transactional
    public CapaResponse reject(Long id, CapaTransitionRequest request) {
        CapaRecord capa = findOrThrow(id);
        if (TERMINAL.contains(capa.getStatus())) {
            throw new IllegalStateException("CAPA " + capa.getCapaNumber() + " is already " + capa.getStatus() + ".");
        }
        CapaStatus from = capa.getStatus();
        capa.setStatus(CapaStatus.REJECTED);
        CapaRecord saved = capaRepository.save(capa);
        appendHistory(saved, from, CapaStatus.REJECTED, request.getActor(), request.getRemarks());
        return toDTO(saved);
    }

    @Override
    public CapaResponse verifySignature(Long id) {
        CapaRecord capa = findOrThrow(id);
        CapaResponse dto = toDTO(capa);
        // Legacy (v1) or not-yet-closed CAPAs have no closure hash: null = "can't verify", not "tampered".
        if (capa.getSignatureVersion() != null && capa.getSignatureVersion() >= CURRENT_SIGNATURE_VERSION) {
            dto.setClosureSignatureValid(SignaturePayload.matches(closureHash(capa), capa.getClosureSignatureHash()));
        }
        return dto;
    }

    @Override
    public CapaResponse getById(Long id) {
        return toDTO(findOrThrow(id));
    }

    @Override
    public List<CapaResponse> getByNcr(Long ncrId) {
        return toBatchDTOs(capaRepository.findByNcrIdOrderByCreatedAtDesc(ncrId));
    }

    @Override
    public List<CapaResponse> getAll(String status) {
        List<CapaRecord> records = (status != null && !status.isBlank())
                ? capaRepository.findByStatus(CapaStatus.valueOf(status.toUpperCase()))
                : capaRepository.findAllByOrderByCreatedAtDesc();
        return toBatchDTOs(records);
    }

    // Shared "advance one stage" logic: validates the CAPA is currently in `expectedCurrent`,
    // moves it to `next`, and appends the history row. Callers set stage-specific fields
    // and call capaRepository.save(...) themselves afterward (mirrors NcrServiceImpl.disposition's
    // "mutate then save" shape).
    private CapaRecord transition(Long id, CapaStatus expectedCurrent, CapaStatus next, CapaTransitionRequest request) {
        CapaRecord capa = findOrThrow(id);
        if (capa.getStatus() != expectedCurrent) {
            throw new IllegalStateException("CAPA " + capa.getCapaNumber() + " must be " + expectedCurrent
                    + " for this action — it is currently " + capa.getStatus() + ".");
        }
        capa.setStatus(next);
        appendHistory(capa, expectedCurrent, next, request.getActor(), request.getRemarks());
        return capa;
    }

    private void appendHistory(CapaRecord capa, CapaStatus from, CapaStatus to, String actor, String remarks) {
        LocalDateTime now = LocalDateTime.now();
        historyRepository.save(CapaHistory.builder()
                .capaRecord(capa)
                .fromStatus(from)
                .toStatus(to)
                .actor(actor)
                .remarks(remarks)
                .signatureHash(computeSignatureHash(actor, now, capa.getId(), remarks))
                .build());

        try {
            inventoryProducer.sendCapaEvent(com.aerospace.inventory_service.event.CapaEvent.builder()
                    .id(capa.getId())
                    .capaNumber(capa.getCapaNumber())
                    .ncrId(capa.getNcr() != null ? capa.getNcr().getId() : null)
                    .ncrNumber(capa.getNcr() != null ? capa.getNcr().getNcrNumber() : capa.getSourceRef())
                    .partName(capa.getNcr() != null ? capa.getNcr().getPartName()
                            : (capa.getTitle() != null ? capa.getTitle() : capa.getSourceType()))
                    .batchNumber(capa.getNcr() != null ? capa.getNcr().getBatchNumber() : null)
                    .capaType(capa.getCapaType() != null ? capa.getCapaType().name() : null)
                    .fromStatus(from != null ? from.name() : null)
                    .toStatus(to.name())
                    .actor(actor)
                    .remarks(remarks)
                    .timestamp(now)
                    .build());
        } catch (Exception ex) {
            log.warn("[CAPA] Failed to publish CAPA event for {}: {}", capa.getCapaNumber(), ex.getMessage());
        }
    }

    // Closure signature: covers the whole investigation, so editing root cause / actions
    // after closure is detectable (hash no longer matches).
    private String closureHash(CapaRecord capa) {
        return new SignaturePayload()
                .put("type", "CAPA_CLOSURE")
                .put("capaNumber", capa.getCapaNumber())
                .put("ncrNumber", capa.getNcr() != null ? capa.getNcr().getNcrNumber() : capa.getSourceRef())
                .put("capaType", capa.getCapaType())
                .put("rootCause", capa.getRootCause())
                .put("correctiveAction", capa.getCorrectiveAction())
                .put("preventiveAction", capa.getPreventiveAction())
                .put("verificationRemarks", capa.getVerificationRemarks())
                .put("signer", capa.getVerifiedByUsername())
                .put("signedAt", capa.getVerifiedAt())
                .sha256Hex();
    }

    private CapaRecord findOrThrow(Long id) {
        return capaRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("CAPA not found: " + id));
    }

    // Same technique as procurement-service's PurchaseOrderServiceImpl.computeSignatureHash.
    // CAPA has no document-version concept, so version is always 1.
    private String computeSignatureHash(String actor, LocalDateTime timestamp, Long entityId, String remarks) {
        try {
            String payload = actor + "|" + timestamp + "|" + entityId + "|1|" + (remarks != null ? remarks : "");
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(payload.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    private List<CapaResponse> toBatchDTOs(List<CapaRecord> records) {
        if (records.isEmpty()) {
            return List.of();
        }
        List<Long> ids = records.stream().map(CapaRecord::getId).toList();
        java.util.Map<Long, List<CapaHistoryDTO>> historyByCapa = historyRepository
                .findByCapaRecordIdInOrderByOccurredAtAsc(ids).stream()
                .collect(java.util.stream.Collectors.groupingBy(
                        h -> h.getCapaRecord().getId(),
                        java.util.stream.Collectors.mapping(h -> CapaHistoryDTO.builder()
                                .fromStatus(h.getFromStatus() != null ? h.getFromStatus().name() : null)
                                .toStatus(h.getToStatus().name())
                                .actor(h.getActor())
                                .remarks(h.getRemarks())
                                .signatureHash(h.getSignatureHash())
                                .occurredAt(h.getOccurredAt())
                                .build(), java.util.stream.Collectors.toList())));
        return records.stream()
                .map(c -> toDTO(c, historyByCapa.getOrDefault(c.getId(), List.of())))
                .toList();
    }

    private CapaResponse toDTO(CapaRecord c) {
        List<CapaHistoryDTO> history = historyRepository.findByCapaRecordIdOrderByOccurredAtAsc(c.getId()).stream()
                .map(h -> CapaHistoryDTO.builder()
                        .fromStatus(h.getFromStatus() != null ? h.getFromStatus().name() : null)
                        .toStatus(h.getToStatus().name())
                        .actor(h.getActor())
                        .remarks(h.getRemarks())
                        .signatureHash(h.getSignatureHash())
                        .occurredAt(h.getOccurredAt())
                        .build())
                .toList();
        return toDTO(c, history);
    }

    private CapaResponse toDTO(CapaRecord c, List<CapaHistoryDTO> history) {

        return CapaResponse.builder()
                .id(c.getId())
                .capaNumber(c.getCapaNumber())
                .ncrId(c.getNcr() != null ? c.getNcr().getId() : null)
                .ncrNumber(c.getNcr() != null ? c.getNcr().getNcrNumber() : null)
                .ncrPartName(c.getNcr() != null ? c.getNcr().getPartName() : null)
                .ncrBatchNumber(c.getNcr() != null ? c.getNcr().getBatchNumber() : null)
                .title(c.getTitle())
                .sourceType(c.getSourceType())
                .sourceRef(c.getSourceRef())
                .auditFindingId(c.getAuditFindingId())
                .capaType(c.getCapaType().name())
                .status(c.getStatus().name())
                .rootCause(c.getRootCause())
                .correctiveAction(c.getCorrectiveAction())
                .preventiveAction(c.getPreventiveAction())
                .targetCloseDate(c.getTargetCloseDate())
                .ownerName(c.getOwnerName())
                .verificationRemarks(c.getVerificationRemarks())
                .verifiedBy(c.getVerifiedBy())
                .verifiedByUsername(c.getVerifiedByUsername())
                .closureSignatureHash(c.getClosureSignatureHash())
                .signatureVersion(c.getSignatureVersion())
                .legacyUnverifiedSigner(Integer.valueOf(1).equals(c.getSignatureVersion()))
                .verifiedAt(c.getVerifiedAt())
                .closedAt(c.getClosedAt())
                .effectivenessDueDate(c.getEffectivenessDueDate())
                .effectivenessStatus(c.getEffectivenessStatus())
                .effectivenessNotes(c.getEffectivenessNotes())
                .effectivenessCheckedBy(c.getEffectivenessCheckedBy())
                .effectivenessCheckedAt(c.getEffectivenessCheckedAt())
                .createdBy(c.getCreatedBy())
                .createdAt(c.getCreatedAt())
                .history(history)
                .build();
    }
}
