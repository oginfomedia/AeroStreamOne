package com.aerospace.inventory_service.service.impl;

import com.aerospace.common.numbering.DocumentSequenceService;
import com.aerospace.inventory_service.dto.*;
import com.aerospace.inventory_service.entity.CapaRecord;
import com.aerospace.inventory_service.entity.CapaStatus;
import com.aerospace.inventory_service.entity.QualityAudit;
import com.aerospace.inventory_service.entity.QualityAuditFinding;
import com.aerospace.inventory_service.exception.ResourceNotFoundException;
import com.aerospace.inventory_service.repository.CapaRepository;
import com.aerospace.inventory_service.repository.QualityAuditFindingRepository;
import com.aerospace.inventory_service.repository.QualityAuditRepository;
import com.aerospace.inventory_service.service.CapaService;
import com.aerospace.inventory_service.service.QualityAuditService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class QualityAuditServiceImpl implements QualityAuditService {

    private static final Set<String> ALLOWED_AUDIT_TYPES =
            Set.of("INTERNAL_AS9100", "CUSTOMER", "NADCAP", "SUPPLIER");
    private static final Set<String> ALLOWED_SEVERITIES =
            Set.of("MAJOR_NC", "MINOR_NC", "OFI", "OBSERVATION");
    private static final Map<String, Set<String>> ALLOWED_STATUS_TRANSITIONS = Map.of(
            "PLANNED", Set.of("IN_PROGRESS", "COMPLETED", "CLOSED", "CANCELLED"),
            "IN_PROGRESS", Set.of("COMPLETED", "CLOSED", "CANCELLED"),
            "COMPLETED", Set.of("CLOSED", "CANCELLED"),
            "CLOSED", Set.of(),
            "CANCELLED", Set.of()
    );

    private final QualityAuditRepository auditRepository;
    private final QualityAuditFindingRepository findingRepository;
    private final CapaRepository capaRepository;
    private final CapaService capaService;
    private final DocumentSequenceService documentSequenceService;

    @Override
    @Transactional
    public QualityAuditResponseDTO createAudit(QualityAuditRequestDTO dto, String createdBy) {
        if (dto.getAuditType() == null || dto.getAuditType().isBlank()) {
            throw new IllegalArgumentException("Audit type is required.");
        }
        String auditType = dto.getAuditType().trim().toUpperCase();
        if (!ALLOWED_AUDIT_TYPES.contains(auditType)) {
            throw new IllegalArgumentException("Invalid audit type '" + dto.getAuditType()
                    + "'. Allowed: INTERNAL_AS9100, CUSTOMER, NADCAP, SUPPLIER.");
        }
        QualityAudit saved = auditRepository.save(QualityAudit.builder()
                .auditNumber(documentSequenceService.generate("AUD"))
                .auditType(auditType)
                .title(dto.getTitle().trim())
                .standardClauses(blankToNull(dto.getStandardClauses()))
                .departmentOrScope(blankToNull(dto.getDepartmentOrScope()))
                .leadAuditor(dto.getLeadAuditor().trim())
                .auditeeContact(blankToNull(dto.getAuditeeContact()))
                .plannedDate(dto.getPlannedDate())
                .status("PLANNED")
                .summaryNotes(blankToNull(dto.getSummaryNotes()))
                .createdBy(createdBy)
                .build());
        log.info("[AUDIT] Scheduled {} — type={}, lead={}", saved.getAuditNumber(), saved.getAuditType(), saved.getLeadAuditor());
        return toDTO(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<QualityAuditResponseDTO> listAudits(String auditType, String status) {
        List<QualityAudit> filtered = auditRepository.findAllByOrderByPlannedDateDesc().stream()
                .filter(a -> auditType == null || auditType.isBlank() || auditType.equalsIgnoreCase(a.getAuditType()))
                .filter(a -> status == null || status.isBlank() || status.equalsIgnoreCase(a.getStatus()))
                .toList();
        if (filtered.isEmpty()) {
            return List.of();
        }
        List<Long> auditIds = filtered.stream().map(QualityAudit::getId).toList();
        Map<Long, List<AuditFindingResponseDTO>> findingsByAudit = findingRepository
                .findByAuditIdInOrderByIdAsc(auditIds).stream()
                .map(this::toFindingDTO)
                .collect(Collectors.groupingBy(AuditFindingResponseDTO::getAuditId));
        return filtered.stream()
                .map(a -> toDTO(a, findingsByAudit.getOrDefault(a.getId(), List.of())))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public QualityAuditResponseDTO getAudit(Long id) {
        return toDTO(findAuditOrThrow(id));
    }

    @Override
    @Transactional
    public QualityAuditResponseDTO updateAuditStatus(Long id, String status, String summaryNotes) {
        if (status == null || status.isBlank()) {
            throw new IllegalArgumentException("Audit status is required.");
        }
        QualityAudit audit = findAuditOrThrow(id);
        String next = status.trim().toUpperCase();
        if (!ALLOWED_STATUS_TRANSITIONS.containsKey(next)) {
            throw new IllegalArgumentException("Unknown audit status '" + status
                    + "'. Allowed: PLANNED, IN_PROGRESS, COMPLETED, CLOSED, CANCELLED.");
        }
        String current = audit.getStatus() != null ? audit.getStatus().trim().toUpperCase() : "PLANNED";
        if (!current.equals(next)) {
            Set<String> allowed = ALLOWED_STATUS_TRANSITIONS.getOrDefault(current, Set.of());
            if (!allowed.contains(next)) {
                throw new IllegalStateException("Cannot transition audit " + audit.getAuditNumber()
                        + " from " + current + " to " + next + ".");
            }
        }
        if ("CLOSED".equals(next)) {
            List<QualityAuditFinding> openNc = findingRepository.findByAuditIdOrderByIdAsc(id).stream()
                    .filter(f -> ("MAJOR_NC".equals(f.getSeverity()) || "MINOR_NC".equals(f.getSeverity()))
                            && !"VERIFIED_CLOSED".equals(f.getStatus()))
                    .toList();
            if (!openNc.isEmpty()) {
                QualityAuditFinding first = openNc.get(0);
                throw new IllegalStateException(
                        "Cannot close audit " + audit.getAuditNumber() + ": Non-Conformance finding "
                                + first.getFindingNumber() + " (" + first.getSeverity() + ") is still " + first.getStatus() + ".");
            }
        }
        if ("IN_PROGRESS".equals(next) && audit.getActualDate() == null) {
            audit.setActualDate(LocalDateTime.now());
        }
        if (summaryNotes != null && !summaryNotes.isBlank()) {
            audit.setSummaryNotes(summaryNotes.trim());
        }
        audit.setStatus(next);
        return toDTO(auditRepository.save(audit));
    }

    @Override
    @Transactional
    public AuditFindingResponseDTO addFinding(Long auditId, AuditFindingRequestDTO dto) {
        QualityAudit audit = findAuditOrThrow(auditId);
        if ("CLOSED".equals(audit.getStatus()) || "CANCELLED".equals(audit.getStatus())) {
            throw new IllegalStateException("Cannot add findings to a " + audit.getStatus()
                    + " audit (" + audit.getAuditNumber() + ").");
        }
        if (dto.getSeverity() == null || dto.getSeverity().isBlank()) {
            throw new IllegalArgumentException("Finding severity is required.");
        }
        String severity = dto.getSeverity().trim().toUpperCase();
        if (!ALLOWED_SEVERITIES.contains(severity)) {
            throw new IllegalArgumentException("Invalid finding severity '" + dto.getSeverity()
                    + "'. Allowed: MAJOR_NC, MINOR_NC, OFI, OBSERVATION.");
        }
        QualityAuditFinding saved = findingRepository.save(QualityAuditFinding.builder()
                .audit(audit)
                .findingNumber(documentSequenceService.generate("FND"))
                .clauseRef(dto.getClauseRef().trim())
                .severity(severity)
                .description(dto.getDescription().trim())
                .objectiveEvidence(blankToNull(dto.getObjectiveEvidence()))
                .status("OPEN")
                .build());
        log.info("[AUDIT] Finding {} added to {} ({} {})",
                saved.getFindingNumber(), audit.getAuditNumber(), saved.getSeverity(), saved.getClauseRef());
        return toFindingDTO(saved);
    }

    @Override
    @Transactional
    public AuditFindingResponseDTO raiseCapaFromFinding(Long findingId, CapaOpenRequest request, String createdBy) {
        QualityAuditFinding finding = findFindingForUpdateOrThrow(findingId);
        if (finding.getLinkedCapaId() != null) {
            throw new IllegalStateException(
                    "CAPA " + finding.getLinkedCapaNumber() + " is already linked to finding " + finding.getFindingNumber());
        }

        CapaOpenRequest req = request != null ? request : new CapaOpenRequest();
        if (req.getCapaType() == null || req.getCapaType().isBlank()) {
            boolean isNc = "MAJOR_NC".equals(finding.getSeverity()) || "MINOR_NC".equals(finding.getSeverity());
            req.setCapaType(isNc ? "CORRECTIVE" : "PREVENTIVE");
        }
        if (req.getTitle() == null || req.getTitle().isBlank()) {
            String raw = finding.getClauseRef() + " — " + finding.getDescription();
            req.setTitle(raw.length() > 240 ? raw.substring(0, 240) : raw);
        }
        req.setSourceType("AUDIT_FINDING");
        req.setSourceRef(finding.getAudit().getAuditNumber() + " / " + finding.getFindingNumber());
        req.setAuditFindingId(finding.getId());
        req.setCreatedBy(createdBy);
        if (req.getRemarks() == null || req.getRemarks().isBlank()) {
            req.setRemarks("Raised from audit finding " + finding.getFindingNumber() + ": " + finding.getDescription());
        }

        CapaResponse capa = capaService.openStandaloneCapa(req);
        finding.setLinkedCapaId(capa.getId());
        finding.setLinkedCapaNumber(capa.getCapaNumber());
        finding.setStatus("CAPA_RAISED");
        return toFindingDTO(findingRepository.save(finding));
    }

    @Override
    @Transactional
    public AuditFindingResponseDTO verifyCloseFinding(Long findingId, String verificationNotes, String verifiedBy) {
        QualityAuditFinding finding = findFindingForUpdateOrThrow(findingId);
        if ("VERIFIED_CLOSED".equals(finding.getStatus())) {
            throw new IllegalStateException("Finding " + finding.getFindingNumber() + " is already verified closed.");
        }
        boolean isNc = "MAJOR_NC".equals(finding.getSeverity()) || "MINOR_NC".equals(finding.getSeverity());
        if (isNc && finding.getLinkedCapaId() == null) {
            throw new IllegalStateException("Raise and close a CAPA before closing Non-Conformance finding "
                    + finding.getFindingNumber() + " (" + finding.getSeverity() + ").");
        }
        if (finding.getLinkedCapaId() != null) {
            CapaRecord capa = capaRepository.findById(finding.getLinkedCapaId())
                    .orElseThrow(() -> new IllegalStateException(
                            "Linked CAPA (#" + finding.getLinkedCapaId() + ") was not found for finding "
                                    + finding.getFindingNumber() + "."));
            if (capa.getStatus() != CapaStatus.CLOSED) {
                throw new IllegalStateException(
                        "Linked CAPA " + capa.getCapaNumber() + " must be CLOSED before closing finding "
                                + finding.getFindingNumber() + " (currently " + capa.getStatus() + ").");
            }
        }
        finding.setStatus("VERIFIED_CLOSED");
        finding.setVerifiedBy(verifiedBy);
        finding.setVerifiedAt(LocalDateTime.now());
        finding.setVerificationNotes(blankToNull(verificationNotes));
        return toFindingDTO(findingRepository.save(finding));
    }

    private QualityAudit findAuditOrThrow(Long id) {
        return auditRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Quality audit not found: " + id));
    }

    private QualityAuditFinding findFindingForUpdateOrThrow(Long id) {
        return findingRepository.findByIdForUpdate(id)
                .or(() -> findingRepository.findById(id))
                .orElseThrow(() -> new ResourceNotFoundException("Audit finding not found: " + id));
    }

    private String blankToNull(String s) {
        return s != null && !s.isBlank() ? s.trim() : null;
    }

    private QualityAuditResponseDTO toDTO(QualityAudit a) {
        List<AuditFindingResponseDTO> findings = findingRepository.findByAuditIdOrderByIdAsc(a.getId()).stream()
                .map(this::toFindingDTO)
                .toList();
        return toDTO(a, findings);
    }

    private QualityAuditResponseDTO toDTO(QualityAudit a, List<AuditFindingResponseDTO> findings) {
        return QualityAuditResponseDTO.builder()
                .id(a.getId())
                .auditNumber(a.getAuditNumber())
                .auditType(a.getAuditType())
                .title(a.getTitle())
                .standardClauses(a.getStandardClauses())
                .departmentOrScope(a.getDepartmentOrScope())
                .leadAuditor(a.getLeadAuditor())
                .auditeeContact(a.getAuditeeContact())
                .plannedDate(a.getPlannedDate())
                .actualDate(a.getActualDate())
                .status(a.getStatus())
                .summaryNotes(a.getSummaryNotes())
                .createdBy(a.getCreatedBy())
                .createdAt(a.getCreatedAt())
                .findings(findings)
                .build();
    }

    private AuditFindingResponseDTO toFindingDTO(QualityAuditFinding f) {
        return AuditFindingResponseDTO.builder()
                .id(f.getId())
                .auditId(f.getAudit().getId())
                .findingNumber(f.getFindingNumber())
                .clauseRef(f.getClauseRef())
                .severity(f.getSeverity())
                .description(f.getDescription())
                .objectiveEvidence(f.getObjectiveEvidence())
                .status(f.getStatus())
                .linkedCapaId(f.getLinkedCapaId())
                .linkedCapaNumber(f.getLinkedCapaNumber())
                .verifiedBy(f.getVerifiedBy())
                .verifiedAt(f.getVerifiedAt())
                .verificationNotes(f.getVerificationNotes())
                .createdAt(f.getCreatedAt())
                .build();
    }
}
