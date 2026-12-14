package com.aerospace.procurement_service.service.impl;

import com.aerospace.common.numbering.DocumentSequenceService;
import com.aerospace.procurement_service.dto.ScarDTOs.*;
import com.aerospace.procurement_service.entity.*;
import com.aerospace.procurement_service.exception.ResourceNotFoundException;
import com.aerospace.procurement_service.repository.PurchaseOrderRepository;
import com.aerospace.procurement_service.repository.SupplierCorrectiveActionRepository;
import com.aerospace.procurement_service.repository.SupplierRepository;
import com.aerospace.procurement_service.service.ScarService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class ScarServiceImpl implements ScarService {

    // ASL scorecard thresholds.
    static final BigDecimal OTD_AT_RISK_BELOW = BigDecimal.valueOf(80);
    static final int PPM_AT_RISK_ABOVE = 25_000;   // > 2.5 % rejected
    static final int PPM_SUSPEND_ABOVE = 50_000;   // > 5 % rejected
    static final long OPEN_SCARS_AT_RISK = 2;
    static final long OPEN_SCARS_SUSPEND = 3;

    // "Open" = still needs action from someone: the supplier (OPEN, REJECTED) or QA
    // (SUPPLIER_RESPONDED). Only CLOSED is done.
    private static final List<ScarStatus> OPEN_STATUSES =
            List.of(ScarStatus.OPEN, ScarStatus.SUPPLIER_RESPONDED, ScarStatus.REJECTED);

    private final SupplierCorrectiveActionRepository scarRepo;
    private final SupplierRepository supplierRepo;
    private final PurchaseOrderRepository poRepo;
    private final DocumentSequenceService documentSequenceService;

    @Override
    @Transactional
    public ScarResponse createAutoScarIfNeeded(Supplier supplier, String poNumber, String skuCode,
                                               String batchNumber, String ncrNumber, int rejectedQty) {
        if (supplier == null || rejectedQty <= 0) {
            return null;
        }
        ScarResponse result = null;
        if (ncrNumber == null || ncrNumber.isBlank()) {
            // Can't raise a SCAR without the NCR it answers to — still re-score below,
            // since the rejected quantity already counts toward PPM.
            log.warn("[SCAR] PO {} SKU {} batch {}: {} rejected but no NCR number — no SCAR raised",
                    poNumber, skuCode, batchNumber, rejectedQty);
        } else {
            var existing = scarRepo.findFirstByNcrNumberAndBatchNumber(ncrNumber, batchNumber);
            if (existing.isPresent()) {
                return toDTO(existing.get()); // Kafka redelivery — already raised and scored
            }
            SupplierCorrectiveAction saved = scarRepo.save(SupplierCorrectiveAction.builder()
                    .scarNumber(documentSequenceService.generate("SCAR"))
                    .supplier(supplier)
                    .poNumber(poNumber)
                    .skuCode(skuCode)
                    .batchNumber(batchNumber)
                    .ncrNumber(ncrNumber)
                    .rejectedQuantity(rejectedQty)
                    .status(ScarStatus.OPEN)
                    .issueSummary("Incoming QA rejected " + rejectedQty + " unit(s) of " + skuCode
                            + (batchNumber != null ? " (batch " + batchNumber + ")" : "")
                            + " under " + ncrNumber + " for PO " + poNumber
                            + ". Provide root cause, corrective and preventive action.")
                    .build());
            log.warn("[SCAR] {} raised for supplier {} (NCR {}, qty={})",
                    saved.getScarNumber(), supplier.getVendorCode(), ncrNumber, rejectedQty);
            result = toDTO(saved);
        }
        rescore(supplier.getId(), true);
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ScarResponse> getAllScars() {
        return scarRepo.findAllByOrderByCreatedAtDesc().stream().map(this::toDTO).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ScarResponse> getScarsForSupplier(Long supplierId) {
        return scarRepo.findBySupplier_IdOrderByCreatedAtDesc(supplierId).stream().map(this::toDTO).toList();
    }

    @Override
    @Transactional
    public ScarResponse respondToScar(Long scarId, Long supplierId, ScarRespondRequest req, String actor) {
        SupplierCorrectiveAction scar = findOrThrow(scarId);
        // supplierId comes from the JWT claim, never the client — a supplier can only
        // ever answer its own SCARs. Same 404 as "doesn't exist" so ids can't be probed.
        if (supplierId == null || !scar.getSupplier().getId().equals(supplierId)) {
            throw new ResourceNotFoundException("SCAR not found: " + scarId);
        }
        if (scar.getStatus() != ScarStatus.OPEN && scar.getStatus() != ScarStatus.REJECTED) {
            throw new IllegalStateException("SCAR " + scar.getScarNumber() + " is " + scar.getStatus()
                    + " — only an OPEN or REJECTED SCAR can be responded to.");
        }
        scar.setRootCause(req.getRootCause().trim());
        scar.setCorrectiveAction(req.getCorrectiveAction().trim());
        scar.setPreventiveAction(req.getPreventiveAction() != null && !req.getPreventiveAction().isBlank()
                ? req.getPreventiveAction().trim() : null);
        scar.setRespondedBy(actor);
        scar.setRespondedAt(LocalDateTime.now());
        scar.setStatus(ScarStatus.SUPPLIER_RESPONDED);
        log.info("[SCAR] {} responded by {} (supplier {})", scar.getScarNumber(), actor, supplierId);
        return toDTO(scarRepo.save(scar));
    }

    @Override
    @Transactional
    public ScarResponse verifyScar(Long scarId, ScarVerifyRequest req, String actor) {
        SupplierCorrectiveAction scar = findOrThrow(scarId);
        if (scar.getStatus() != ScarStatus.SUPPLIER_RESPONDED) {
            throw new IllegalStateException("SCAR " + scar.getScarNumber() + " is " + scar.getStatus()
                    + " — the supplier must submit a response before it can be verified.");
        }
        boolean approved = Boolean.TRUE.equals(req.getApproved());
        scar.setVerificationRemarks(req.getRemarks().trim());
        scar.setStatus(approved ? ScarStatus.CLOSED : ScarStatus.REJECTED);
        if (approved) {
            scar.setClosedBy(actor);
            scar.setClosedAt(LocalDateTime.now());
        }
        SupplierCorrectiveAction saved = scarRepo.save(scar);
        log.info("[SCAR] {} {} by {}", scar.getScarNumber(), approved ? "CLOSED" : "REJECTED back to supplier", actor);
        rescore(scar.getSupplier().getId(), false);
        return toDTO(saved);
    }

    private static String waitingFor(ScarStatus status) {
        return switch (status) {
            case OPEN -> "waiting for the supplier's response";
            case SUPPLIER_RESPONDED -> "waiting for QA to verify";
            case REJECTED -> "rejected, waiting for the supplier to respond again";
            default -> status.name();
        };
    }

    @Override
    @Transactional
    public SupplierScorecard recalculateScorecard(Long supplierId) {
        return rescore(supplierId, false);
    }

    // Not readOnly: viewing the scorecard also refreshes the stored figures shown on
    // the supplier list.
    @Override
    @Transactional
    public SupplierScorecard getScorecard(Long supplierId) {
        return rescore(supplierId, false);
    }

    @Override
    @Transactional
    public Supplier liftAslSuspension(Long supplierId, String actor) {
        Supplier supplier = supplierRepo.findById(supplierId)
                .orElseThrow(() -> new ResourceNotFoundException("Supplier not found: " + supplierId));
        if (!supplier.isAslSuspended()) {
            throw new IllegalStateException("Supplier " + supplier.getVendorCode() + " is not ASL-suspended.");
        }
        List<SupplierCorrectiveAction> openScars =
                scarRepo.findBySupplier_IdAndStatusInOrderByCreatedAtAsc(supplierId, OPEN_STATUSES);
        if (!openScars.isEmpty()) {
            String details = openScars.stream()
                    .map(s -> s.getScarNumber() + " (" + waitingFor(s.getStatus()) + ")")
                    .collect(java.util.stream.Collectors.joining(", "));
            throw new IllegalStateException("Can't lift the suspension: " + openScars.size()
                    + (openScars.size() == 1 ? " SCAR is" : " SCARs are") + " still open: " + details
                    + ". Every SCAR must be verified and closed first.");
        }
        supplier.setAslSuspended(false);
        supplierRepo.save(supplier);
        log.warn("[ASL] Suspension lifted for supplier {} by {}", supplier.getVendorCode(), actor);
        rescore(supplierId, false); // risk level back to what the figures say (LOW / AT_RISK)
        return supplierRepo.findById(supplierId).orElse(supplier);
    }

    // OTD% = POs whose first GRN arrived on/before the delivery date ÷ POs with a GRN.
    // PPM  = rejected ÷ received units × 1,000,000 (lifetime, across all of this
    //        supplier's PO lines).
    // AT_RISK: OTD < 80 %, PPM > 25,000 or ≥ 2 open SCARs.
    // Suspend: PPM > 50,000 or ≥ 3 open SCARs — applied only when allowAutoSuspend (a new
    //          rejection just came in). Otherwise a lifted suspension would snap straight
    //          back on the next GRN, since lifetime PPM doesn't drop by itself.
    private SupplierScorecard rescore(Long supplierId, boolean allowAutoSuspend) {
        Supplier supplier = supplierRepo.findById(supplierId)
                .orElseThrow(() -> new ResourceNotFoundException("Supplier not found: " + supplierId));
        List<PurchaseOrder> pos = poRepo.findBySupplier_IdOrderByOrderDateDesc(supplierId);

        int deliveredCount = 0;
        int onTimeCount = 0;
        long totalReceived = 0;
        long totalRejected = 0;
        for (PurchaseOrder po : pos) {
            if (po.getOnTimeDelivery() != null) {
                deliveredCount++;
                if (po.getOnTimeDelivery()) onTimeCount++;
            }
            if (po.getItems() != null) {
                for (POLineItem line : po.getItems()) {
                    totalReceived += line.getReceivedQuantity() != null ? line.getReceivedQuantity() : 0;
                    totalRejected += line.getRejectedQuantity() != null ? line.getRejectedQuantity() : 0;
                }
            }
        }

        // No delivery history yet → no OTD figure (null), rather than a made-up 100 %.
        BigDecimal otdPercent = deliveredCount > 0
                ? BigDecimal.valueOf(onTimeCount * 100L).divide(BigDecimal.valueOf(deliveredCount), 2, RoundingMode.HALF_UP)
                : null;
        int defectPpm = totalReceived > 0
                ? (int) Math.min(1_000_000L, (totalRejected * 1_000_000L) / totalReceived)
                : 0;
        long openScars = scarRepo.countBySupplier_IdAndStatusIn(supplierId, OPEN_STATUSES);

        boolean breachesSuspend = defectPpm > PPM_SUSPEND_ABOVE || openScars >= OPEN_SCARS_SUSPEND;
        boolean atRisk = breachesSuspend
                || (otdPercent != null && otdPercent.compareTo(OTD_AT_RISK_BELOW) < 0)
                || defectPpm > PPM_AT_RISK_ABOVE
                || openScars >= OPEN_SCARS_AT_RISK;

        if (allowAutoSuspend && breachesSuspend && !supplier.isAslSuspended()) {
            supplier.setAslSuspended(true);
            log.warn("[ASL] Supplier {} AUTO-SUSPENDED — PPM={}, open SCARs={}",
                    supplier.getVendorCode(), defectPpm, openScars);
        }
        String riskLevel = supplier.isAslSuspended() ? "SUSPENDED" : atRisk ? "AT_RISK" : "LOW";

        supplier.setOtdPercent(otdPercent);
        supplier.setDefectPpm(defectPpm);
        supplier.setAslRiskLevel(riskLevel);
        supplier.setScorecardUpdatedAt(LocalDateTime.now());
        supplierRepo.save(supplier);

        return SupplierScorecard.builder()
                .supplierId(supplier.getId())
                .supplierName(supplier.getName())
                .vendorCode(supplier.getVendorCode())
                .totalPosEvaluated(deliveredCount)
                .onTimeDeliveries(onTimeCount)
                .otdPercent(otdPercent)
                .totalUnitsReceived(totalReceived)
                .totalUnitsRejected(totalRejected)
                .defectPpm(defectPpm)
                .openScars(openScars)
                .aslRiskLevel(riskLevel)
                .aslSuspended(supplier.isAslSuspended())
                .updatedAt(supplier.getScorecardUpdatedAt())
                .build();
    }

    private SupplierCorrectiveAction findOrThrow(Long id) {
        return scarRepo.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("SCAR not found: " + id));
    }

    private ScarResponse toDTO(SupplierCorrectiveAction s) {
        boolean overdue = s.getDueDate() != null && s.getDueDate().isBefore(LocalDate.now())
                && (s.getStatus() == ScarStatus.OPEN || s.getStatus() == ScarStatus.REJECTED);
        return ScarResponse.builder()
                .id(s.getId())
                .scarNumber(s.getScarNumber())
                .supplierId(s.getSupplier().getId())
                .supplierName(s.getSupplier().getName())
                .poNumber(s.getPoNumber())
                .skuCode(s.getSkuCode())
                .batchNumber(s.getBatchNumber())
                .ncrNumber(s.getNcrNumber())
                .rejectedQuantity(s.getRejectedQuantity())
                .status(s.getStatus().name())
                .issueSummary(s.getIssueSummary())
                .dueDate(s.getDueDate())
                .overdue(overdue)
                .rootCause(s.getRootCause())
                .correctiveAction(s.getCorrectiveAction())
                .preventiveAction(s.getPreventiveAction())
                .respondedBy(s.getRespondedBy())
                .respondedAt(s.getRespondedAt())
                .verificationRemarks(s.getVerificationRemarks())
                .closedBy(s.getClosedBy())
                .closedAt(s.getClosedAt())
                .createdAt(s.getCreatedAt())
                .build();
    }
}
