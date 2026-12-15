package com.aerospace.inventory_service.service.impl;

import com.aerospace.common.numbering.DocumentSequenceService;
import com.aerospace.inventory_service.client.EcnCrossServiceClient;
import com.aerospace.inventory_service.dto.*;
import com.aerospace.inventory_service.entity.*;
import com.aerospace.inventory_service.exception.ResourceNotFoundException;
import com.aerospace.inventory_service.repository.*;
import com.aerospace.inventory_service.security.Signer;
import com.aerospace.inventory_service.service.EcnService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class EcnServiceImpl implements EcnService {

    private final EngineeringChangeOrderRepository ecoRepository;
    private final PartRepository partRepository;
    private final StockBalanceRepository stockBalanceRepository;
    private final BomLineRepository bomLineRepository;
    private final BomHeaderRepository bomHeaderRepository;
    private final DocumentSequenceService sequenceService;
    private final EcnCrossServiceClient crossServiceClient;
    private final ObjectMapper objectMapper;

    // An ECO in any of these states still intends to change the part.
    private static final List<EcnStatus> OPEN_STATUSES = List.of(
            EcnStatus.DRAFT, EcnStatus.IMPACT_ANALYZED, EcnStatus.PENDING_APPROVAL,
            EcnStatus.APPROVED, EcnStatus.REJECTED);

    @Override
    @Transactional
    public EcnResponseDTO createEco(EcnCreateRequestDTO req, Signer creator) {
        Part part = partRepository.findById(req.getPartId())
                .orElseThrow(() -> new ResourceNotFoundException("Part not found: " + req.getPartId()));

        String proposedRev = req.getProposedRevision().trim().toUpperCase();
        String currentRev = part.getRevision() != null ? part.getRevision() : "A";

        // Cut-over always moves the part to the proposed revision and opens a Delta FAI for it,
        // so an ECO that "changes" A to A would do nothing (and its FAI would be refused as a duplicate).
        if (proposedRev.equalsIgnoreCase(currentRev)) {
            throw new IllegalArgumentException("Proposed revision " + proposedRev
                    + " is the part's current revision. An ECO must move the part to a new revision.");
        }
        // One open change per part: two parallel ECOs would both be based on the same current
        // revision, and the second cut-over would overwrite the first.
        if (ecoRepository.existsByPartIdAndStatusIn(part.getId(), OPEN_STATUSES)) {
            throw new IllegalStateException("Part " + part.getSkuCode() + " already has an open ECO. "
                    + "Implement or cancel it before raising another.");
        }

        EcnChangeType changeType = EcnChangeType.REVISION_UPGRADE;
        if (req.getChangeType() != null && !req.getChangeType().isBlank()) {
            try {
                changeType = EcnChangeType.valueOf(req.getChangeType().trim().toUpperCase());
            } catch (IllegalArgumentException ex) {
                throw new IllegalArgumentException("Unknown change type: " + req.getChangeType());
            }
        }

        EngineeringChangeOrder eco = EngineeringChangeOrder.builder()
                .ecoNumber(sequenceService.generate("ECO"))
                .partId(part.getId())
                .partSkuCode(part.getSkuCode())
                .partName(part.getName())
                .currentRevision(currentRev)
                .proposedRevision(proposedRev)
                .proposedDrawingNumber(req.getProposedDrawingNumber() != null
                        ? req.getProposedDrawingNumber() : part.getDrawingNumber())
                .proposedSpecification(req.getProposedSpecification() != null
                        ? req.getProposedSpecification() : part.getSpecification())
                .changeType(changeType)
                .changeReason(req.getChangeReason().trim())
                .customerMrbRequired(req.isCustomerMrbRequired())
                .customerConcessionRef(req.getCustomerConcessionRef())
                .cutoverDate(req.getCutoverDate())
                .status(EcnStatus.DRAFT)
                .createdBy(creator.username())
                .build();

        return toDTO(ecoRepository.save(eco));
    }

    @Override
    @Transactional(readOnly = true)
    public List<EcnResponseDTO> listAll() {
        return ecoRepository.findAllByOrderByCreatedAtDesc().stream().map(this::toDTO).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<EcnResponseDTO> listByPart(Long partId) {
        return ecoRepository.findByPartIdOrderByCreatedAtDesc(partId).stream().map(this::toDTO).toList();
    }

    @Override
    @Transactional
    public EcnResponseDTO analyzeImpact(Long ecoId) {
        EngineeringChangeOrder eco = findOrThrow(ecoId);
        if (eco.getStatus() == EcnStatus.IMPLEMENTED || eco.getStatus() == EcnStatus.CANCELLED) {
            throw new IllegalStateException("Cannot re-analyze a closed ECO.");
        }
        // Approvers signed against the recorded impact; changing it under them would invalidate that.
        if (eco.getStatus() == EcnStatus.PENDING_APPROVAL || eco.getStatus() == EcnStatus.APPROVED) {
            throw new IllegalStateException("Impact cannot be re-analyzed while the ECO is " + eco.getStatus()
                    + ". Reject it first, then re-analyze and resubmit.");
        }

        // 1. Local stock impact
        List<StockBalance> balances = stockBalanceRepository.findAllBalancesByPart(eco.getPartId());
        int approved = sumByStatus(balances, StockStatus.APPROVED);
        int pendingQa = sumByStatus(balances, StockStatus.PENDING_QA);
        int reserved = sumByStatus(balances, StockStatus.RESERVED);

        // 2. Local where-used BOM impact (BOMs still in use or being prepared)
        List<String> whereUsed = bomLineRepository.findByComponentPartId(eco.getPartId()).stream()
                .map(line -> line.getBomHeader())
                .filter(Objects::nonNull)
                .filter(bh -> bh.getStatus() != BomStatus.OBSOLETE)
                .map(bh -> {
                    Part p = partRepository.findById(bh.getParentPartId()).orElse(null);
                    String sku = p != null ? p.getSkuCode() : ("Part#" + bh.getParentPartId());
                    return sku + " (" + bh.getBomType() + " Rev " + bh.getBomRevision() + ")";
                })
                .distinct()
                .toList();

        // 3. Cross-service impact: WIP orders, routings and open POs
        List<String> warnings = new ArrayList<>();
        List<String> wipOrders = crossServiceClient.findActiveProductionOrders(eco.getPartId(), warnings);
        List<String> routings = crossServiceClient.findAffectedRoutings(eco.getPartSkuCode(), warnings);
        List<String> openPos = crossServiceClient.findOpenPurchaseOrders(eco.getPartSkuCode(), warnings);

        EcnImpactSummaryDTO summary = EcnImpactSummaryDTO.builder()
                .partId(eco.getPartId())
                .skuCode(eco.getPartSkuCode())
                .approvedStockQty(approved)
                .pendingQaStockQty(pendingQa)
                .reservedStockQty(reserved)
                .whereUsedParentParts(whereUsed)
                .activeProductionOrders(wipOrders)
                .affectedRoutingTemplates(routings)
                .openPurchaseOrders(openPos)
                .warnings(warnings)
                .build();

        try {
            eco.setImpactSummaryJson(objectMapper.writeValueAsString(summary));
        } catch (Exception e) {
            throw new IllegalStateException("Failed to serialize impact summary", e);
        }
        if (eco.getStatus() == EcnStatus.DRAFT) {
            eco.setStatus(EcnStatus.IMPACT_ANALYZED);
        }
        return toDTO(ecoRepository.save(eco));
    }

    @Override
    @Transactional
    public EcnResponseDTO submitForApproval(Long ecoId, Signer actor) {
        EngineeringChangeOrder eco = findOrThrow(ecoId);
        if (eco.getStatus() == EcnStatus.DRAFT) {
            analyzeImpact(ecoId);
            eco = findOrThrow(ecoId);
        }
        if (eco.getStatus() != EcnStatus.IMPACT_ANALYZED && eco.getStatus() != EcnStatus.REJECTED) {
            throw new IllegalStateException("Only IMPACT_ANALYZED or REJECTED ECOs can be submitted.");
        }
        eco.setEngApprovedBy(null); eco.setEngApprovedAt(null); eco.setEngRemarks(null);
        eco.setQaApprovedBy(null); eco.setQaApprovedAt(null); eco.setQaRemarks(null);
        eco.setMrbApprovedBy(null); eco.setMrbApprovedAt(null); eco.setMrbRemarks(null);
        eco.setRejectionReason(null);
        eco.setStatus(EcnStatus.PENDING_APPROVAL);
        return toDTO(ecoRepository.save(eco));
    }

    @Override
    @Transactional
    public EcnResponseDTO approveEngineering(Long ecoId, EcnApprovalRequestDTO req, Signer signer) {
        // Role is enforced by @PreAuthorize on the controller (PRODUCTION_ENGINEER / MANAGER / ADMIN).
        EngineeringChangeOrder eco = requirePending(ecoId);
        assertNotCreator(eco, signer);
        if (eco.getEngApprovedBy() != null) {
            throw new IllegalStateException("Engineering approval already recorded by " + eco.getEngApprovedBy());
        }
        eco.setEngApprovedBy(signer.username());
        eco.setEngApprovedAt(LocalDateTime.now());
        eco.setEngRemarks(req != null ? req.getRemarks() : null);
        promoteIfFullyApproved(eco);
        return toDTO(ecoRepository.save(eco));
    }

    @Override
    @Transactional
    public EcnResponseDTO approveQa(Long ecoId, EcnApprovalRequestDTO req, Signer signer) {
        // Role is enforced by @PreAuthorize on the controller (QA_INSPECTOR / MANAGER / ADMIN).
        EngineeringChangeOrder eco = requirePending(ecoId);
        assertNotCreator(eco, signer);
        if (signer.username().equalsIgnoreCase(eco.getEngApprovedBy())) {
            throw new IllegalStateException("AS9100 Separation of Duties: QA approver must differ from Engineering approver.");
        }
        if (eco.getQaApprovedBy() != null) {
            throw new IllegalStateException("QA approval already recorded by " + eco.getQaApprovedBy());
        }
        eco.setQaApprovedBy(signer.username());
        eco.setQaApprovedAt(LocalDateTime.now());
        eco.setQaRemarks(req != null ? req.getRemarks() : null);
        promoteIfFullyApproved(eco);
        return toDTO(ecoRepository.save(eco));
    }

    @Override
    @Transactional
    public EcnResponseDTO approveCustomerMrb(Long ecoId, EcnApprovalRequestDTO req, Signer signer) {
        // Role is enforced by @PreAuthorize on the controller (MANAGER / ADMIN).
        EngineeringChangeOrder eco = requirePending(ecoId);
        assertNotCreator(eco, signer);
        String ref = req != null && req.getCustomerConcessionRef() != null && !req.getCustomerConcessionRef().isBlank()
                ? req.getCustomerConcessionRef().trim()
                : eco.getCustomerConcessionRef();
        if (eco.isCustomerMrbRequired() && (ref == null || ref.isBlank())) {
            throw new IllegalArgumentException("Customer Concession / Authorization reference is mandatory for MRB approval.");
        }
        eco.setCustomerConcessionRef(ref);
        eco.setMrbApprovedBy(signer.username());
        eco.setMrbApprovedAt(LocalDateTime.now());
        eco.setMrbRemarks(req != null ? req.getRemarks() : null);
        promoteIfFullyApproved(eco);
        return toDTO(ecoRepository.save(eco));
    }

    @Override
    @Transactional
    public EcnResponseDTO reject(Long ecoId, EcnApprovalRequestDTO req, Signer signer) {
        EngineeringChangeOrder eco = requirePending(ecoId);
        eco.setStatus(EcnStatus.REJECTED);
        eco.setRejectionReason((req != null && req.getRemarks() != null)
                ? req.getRemarks() : ("Rejected by " + signer.username()));
        return toDTO(ecoRepository.save(eco));
    }

    @Override
    @Transactional
    public EcnResponseDTO cutOver(Long ecoId, Signer actor) {
        EngineeringChangeOrder eco = findOrThrow(ecoId);
        if (eco.getStatus() != EcnStatus.APPROVED) {
            throw new IllegalStateException("Cut-over requires ECO status APPROVED (all required sign-offs complete).");
        }

        // 1. Update the part master's revision / drawing / specification
        Part part = partRepository.findById(eco.getPartId())
                .orElseThrow(() -> new ResourceNotFoundException("Part not found: " + eco.getPartId()));
        String liveRev = part.getRevision() != null ? part.getRevision() : "A";
        if (!liveRev.equalsIgnoreCase(eco.getCurrentRevision())) {
            throw new IllegalStateException("ECO " + eco.getEcoNumber() + " was raised against revision "
                    + eco.getCurrentRevision() + ", but the part is now at revision " + liveRev
                    + ". Cancel this ECO and raise a new one from the current revision.");
        }
        part.setRevision(eco.getProposedRevision());
        if (eco.getProposedDrawingNumber() != null && !eco.getProposedDrawingNumber().isBlank()) {
            part.setDrawingNumber(eco.getProposedDrawingNumber());
        }
        if (eco.getProposedSpecification() != null && !eco.getProposedSpecification().isBlank()) {
            part.setSpecification(eco.getProposedSpecification());
        }
        part.setEffectivityFromDate(eco.getCutoverDate() != null ? eco.getCutoverDate() : LocalDate.now());
        partRepository.save(part);

        // 2. Activate the new revision's DRAFT BOM, and retire the old revision's ACTIVE BOM
        List<BomHeader> boms = bomHeaderRepository.findByParentPartIdOrderByBomTypeAscBomRevisionDesc(part.getId());
        for (BomHeader bh : boms) {
            if (bh.getBomRevision().equalsIgnoreCase(eco.getProposedRevision()) && bh.getStatus() == BomStatus.DRAFT) {
                bh.setStatus(BomStatus.ACTIVE);
                bh.setEffectiveFrom(LocalDate.now());
                bomHeaderRepository.save(bh);
            } else if (!bh.getBomRevision().equalsIgnoreCase(eco.getProposedRevision()) && bh.getStatus() == BomStatus.ACTIVE) {
                // ...but only when a BOM of the same type exists for the new revision to replace it
                boolean hasNewOfSameType = boms.stream().anyMatch(x ->
                        x.getBomType() == bh.getBomType()
                                && x.getBomRevision().equalsIgnoreCase(eco.getProposedRevision()));
                if (hasNewOfSameType) {
                    bh.setStatus(BomStatus.OBSOLETE);
                    bomHeaderRepository.save(bh);
                }
            }
        }

        eco.setImplementedBy(actor.username());
        eco.setImplementedAt(LocalDateTime.now());
        if (eco.getCutoverDate() == null) eco.setCutoverDate(LocalDate.now());
        eco.setStatus(EcnStatus.IMPLEMENTED);
        // Write all local changes to the database BEFORE calling qa-service: if a constraint fails
        // it fails here, before an FAI exists in qa-service that this ECO would not record.
        ecoRepository.saveAndFlush(eco);

        // 3. Open the Delta FAI in qa-service (AS9102 §4.4). Last step, so a failure leaves only a note.
        List<String> warnings = new ArrayList<>();
        String faiNumber = crossServiceClient.triggerDeltaFai(
                part.getId(), part.getName(), part.getSkuCode(),
                part.getRevision(), part.getDrawingNumber(), warnings);
        eco.setTriggeredFaiNumber(faiNumber);
        // Keep the notes (they used to be discarded, hiding why no FAI was opened).
        if (!warnings.isEmpty()) {
            String notes = String.join(" | ", warnings);
            eco.setCutoverNotes(notes.length() > 1000 ? notes.substring(0, 1000) : notes);
        }

        log.info("[ECO] {} cut over by {}: part={} {}->{}, triggeredFAI={}",
                eco.getEcoNumber(), actor.username(), part.getSkuCode(),
                eco.getCurrentRevision(), eco.getProposedRevision(), faiNumber);

        return toDTO(ecoRepository.save(eco));
    }

    @Override
    @Transactional
    public EcnResponseDTO cancel(Long ecoId, EcnApprovalRequestDTO req, Signer actor) {
        EngineeringChangeOrder eco = findOrThrow(ecoId);
        if (eco.getStatus() == EcnStatus.IMPLEMENTED || eco.getStatus() == EcnStatus.CANCELLED) {
            throw new IllegalStateException("ECO " + eco.getEcoNumber() + " is already " + eco.getStatus() + ".");
        }
        boolean isCreator = eco.getCreatedBy() != null && eco.getCreatedBy().equalsIgnoreCase(actor.username());
        boolean isManager = actor.roles().contains("MANAGER") || actor.roles().contains("ADMIN");
        if (!isCreator && !isManager) {
            throw new IllegalStateException("Only the ECO's originator or a MANAGER / ADMIN can cancel it.");
        }
        String remarks = req != null && req.getRemarks() != null && !req.getRemarks().isBlank()
                ? req.getRemarks().trim() : null;
        eco.setStatus(EcnStatus.CANCELLED);
        eco.setRejectionReason("Cancelled by " + actor.username() + (remarks != null ? ": " + remarks : ""));
        return toDTO(ecoRepository.save(eco));
    }

    private void promoteIfFullyApproved(EngineeringChangeOrder eco) {
        boolean engDone = eco.getEngApprovedBy() != null;
        boolean qaDone = eco.getQaApprovedBy() != null;
        boolean mrbDone = !eco.isCustomerMrbRequired() || eco.getMrbApprovedBy() != null;
        if (engDone && qaDone && mrbDone) {
            eco.setStatus(EcnStatus.APPROVED);
        }
    }

    private void assertNotCreator(EngineeringChangeOrder eco, Signer signer) {
        if (eco.getCreatedBy() != null && eco.getCreatedBy().equalsIgnoreCase(signer.username())) {
            throw new IllegalStateException("You cannot approve your own Engineering Change Order.");
        }
    }

    private EngineeringChangeOrder requirePending(Long ecoId) {
        EngineeringChangeOrder eco = findOrThrow(ecoId);
        if (eco.getStatus() != EcnStatus.PENDING_APPROVAL) {
            throw new IllegalStateException("ECO must be in PENDING_APPROVAL status (current: " + eco.getStatus() + ").");
        }
        return eco;
    }

    private EngineeringChangeOrder findOrThrow(Long id) {
        return ecoRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("ECO not found: " + id));
    }

    private int sumByStatus(List<StockBalance> balances, StockStatus status) {
        return balances.stream()
                .filter(b -> b.getStatus() == status && b.getQuantity() != null)
                .mapToInt(StockBalance::getQuantity)
                .sum();
    }

    private EcnResponseDTO toDTO(EngineeringChangeOrder e) {
        EcnImpactSummaryDTO impact = null;
        if (e.getImpactSummaryJson() != null && !e.getImpactSummaryJson().isBlank()) {
            try {
                impact = objectMapper.readValue(e.getImpactSummaryJson(), EcnImpactSummaryDTO.class);
            } catch (Exception ignored) {}
        }
        return EcnResponseDTO.builder()
                .id(e.getId())
                .ecoNumber(e.getEcoNumber())
                .partId(e.getPartId())
                .partSkuCode(e.getPartSkuCode())
                .partName(e.getPartName())
                .currentRevision(e.getCurrentRevision())
                .proposedRevision(e.getProposedRevision())
                .proposedDrawingNumber(e.getProposedDrawingNumber())
                .proposedSpecification(e.getProposedSpecification())
                .changeType(e.getChangeType().name())
                .changeReason(e.getChangeReason())
                .impactSummary(impact)
                .status(e.getStatus().name())
                .engApprovedBy(e.getEngApprovedBy())
                .engApprovedAt(e.getEngApprovedAt())
                .engRemarks(e.getEngRemarks())
                .qaApprovedBy(e.getQaApprovedBy())
                .qaApprovedAt(e.getQaApprovedAt())
                .qaRemarks(e.getQaRemarks())
                .customerMrbRequired(e.isCustomerMrbRequired())
                .customerConcessionRef(e.getCustomerConcessionRef())
                .mrbApprovedBy(e.getMrbApprovedBy())
                .mrbApprovedAt(e.getMrbApprovedAt())
                .mrbRemarks(e.getMrbRemarks())
                .cutoverDate(e.getCutoverDate())
                .implementedBy(e.getImplementedBy())
                .implementedAt(e.getImplementedAt())
                .triggeredFaiNumber(e.getTriggeredFaiNumber())
                .cutoverNotes(e.getCutoverNotes())
                .rejectionReason(e.getRejectionReason())
                .createdBy(e.getCreatedBy())
                .createdAt(e.getCreatedAt())
                .updatedAt(e.getUpdatedAt())
                .build();
    }
}