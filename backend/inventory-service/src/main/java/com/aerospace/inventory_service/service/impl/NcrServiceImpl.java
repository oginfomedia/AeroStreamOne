package com.aerospace.inventory_service.service.impl;

import com.aerospace.inventory_service.dto.DispositionRequest;
import com.aerospace.inventory_service.dto.MrbDecisionRequest;
import com.aerospace.inventory_service.dto.NcrResponse;
import com.aerospace.inventory_service.entity.CapaStatus;
import com.aerospace.inventory_service.entity.DispositionType;
import com.aerospace.inventory_service.entity.NcrStatus;
import com.aerospace.inventory_service.entity.NonConformanceReport;
import com.aerospace.inventory_service.entity.StockBalance;
import com.aerospace.inventory_service.entity.StockStatus;
import com.aerospace.inventory_service.exception.ResourceNotFoundException;
import com.aerospace.inventory_service.mapper.NcrMapper;
import com.aerospace.inventory_service.repository.CapaRepository;
import com.aerospace.inventory_service.repository.NcrRepository;
import com.aerospace.inventory_service.repository.StockBalanceRepository;
import com.aerospace.inventory_service.security.SignaturePayload;
import com.aerospace.inventory_service.security.Signer;
import com.aerospace.inventory_service.service.NcrService;
import com.aerospace.inventory_service.service.TransactionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.aerospace.inventory_service.entity.Part;
import com.aerospace.inventory_service.event.VendorReturnEvent;
import com.aerospace.inventory_service.event.producer.InventoryProducer;
import com.aerospace.inventory_service.repository.PartRepository;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Slf4j
public class NcrServiceImpl implements NcrService {

    private static final List<CapaStatus> CAPA_TERMINAL = List.of(CapaStatus.CLOSED, CapaStatus.REJECTED);
    private static final int CURRENT_SIGNATURE_VERSION = 2;

    private final NcrRepository ncrRepository;
    private final StockBalanceRepository balanceRepository;
    private final TransactionService transactionService;
    private final NcrMapper mapper;
    private final PartRepository partRepository;
    private final InventoryProducer inventoryProducer;
    private final CapaRepository capaRepository;

    // Same "any non-terminal CAPA" rule CapaServiceImpl.openCapa() enforces server-side —
    // exposed here too so the frontend can show "CAPA Already Raised" instead of a button
    // that's just going to fail with a 409.
    private boolean hasActiveCapa(Long ncrId) {
        return capaRepository.findByNcrIdOrderByCreatedAtDesc(ncrId).stream()
                .anyMatch(c -> !CAPA_TERMINAL.contains(c.getStatus()));
    }

    private NcrResponse toDTOWithCapaFlag(NonConformanceReport ncr) {
        NcrResponse dto = mapper.toDTO(ncr);
        dto.setHasActiveCapa(hasActiveCapa(ncr.getId()));
        return dto;
    }

    @Override
    public List<NcrResponse> getAll(String status) {
        List<NonConformanceReport> ncrs = (status != null && !status.isBlank())
                ? ncrRepository.findByStatus(NcrStatus.valueOf(status.toUpperCase()))
                : ncrRepository.findAll();
        return ncrs.stream().map(this::toDTOWithCapaFlag).toList();
    }

    @Override
    public NcrResponse getById(Long id) {
        return toDTOWithCapaFlag(findOrThrow(id));
    }

    // ------------------------------------------------------------------------------------
    // Step 1 — QA signs the disposition. username/displayName come from the JWT
    // (NcrController), never from the request body.
    // ------------------------------------------------------------------------------------
    @Override
    @Transactional
    @CacheEvict(value = "dashboardStats", allEntries = true)
    public NcrResponse disposition(Long id, DispositionRequest request, Signer signer) {
        String username = signer.username();
        String displayName = signer.displayName();
        requireSigner(username);
        // Locked read: two concurrent disposition calls against the same NCR must not both
        // proceed. The second caller blocks here until the first commits, then fails below.
        NonConformanceReport ncr = lockOrThrow(id);
        if (ncr.getStatus() == NcrStatus.DISPOSITIONED) {
            throw new IllegalStateException("NCR " + ncr.getNcrNumber() + " has already been dispositioned.");
        }
        if (ncr.getStatus() == NcrStatus.PENDING_MRB_APPROVAL) {
            throw new IllegalStateException("NCR " + ncr.getNcrNumber()
                    + " already has a " + ncr.getDispositionType() + " proposal waiting for MRB approval.");
        }
        if (isBlank(request.getRemarks())) {
            throw new IllegalArgumentException("Disposition remarks are required for traceability.");
        }

        DispositionType type = parseType(request.getDispositionType());
        String concessionRef = isBlank(request.getCustomerConcessionRef()) ? null : request.getCustomerConcessionRef().trim();
        if (type == DispositionType.USE_AS_IS && concessionRef == null) {
            throw new IllegalArgumentException(
                    "USE_AS_IS needs the customer's concession / deviation reference number.");
        }

        // Fail early if there is nothing to disposition (same message as the stock step).
        if (balanceRepository.findAllByPartIdAndBatchNumberAndStatusOrderByIdAsc(
                ncr.getPartId(), ncr.getBatchNumber(), StockStatus.REJECTED).isEmpty()) {
            throw noRejectedStock(ncr);
        }

        // Truncated to micros = what Postgres timestamp(6) stores, so the hash can be re-computed later.
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.MICROS);

        ncr.setDispositionType(type);
        ncr.setDispositionRemarks(request.getRemarks());
        ncr.setCustomerConcessionRef(concessionRef);
        ncr.setDispositionedBy(displayName);
        ncr.setDispositionedUsername(username);
        ncr.setDispositionedByRoles(signer.rolesCsv());
        ncr.setDispositionedAt(now);
        ncr.setSignatureVersion(CURRENT_SIGNATURE_VERSION);
        ncr.setDispositionSignatureHash(dispositionHash(ncr));
        // Fresh proposal: wipe whatever a previous (rejected) MRB round left behind.
        ncr.setMrbApprovedBy(null);
        ncr.setMrbApprovedByUsername(null);
        ncr.setMrbApprovedByRoles(null);
        ncr.setMrbApprovedAt(null);
        ncr.setMrbApprovalSignatureHash(null);

        if (type.requiresMrb()) {
            // USE_AS_IS / REWORK: proposal only. Stock stays REJECTED until a second,
            // different person signs approveMrb().
            ncr.setStatus(NcrStatus.PENDING_MRB_APPROVAL);
            NonConformanceReport saved = ncrRepository.save(ncr);
            log.info("[NCR] {} {} proposed by {} — awaiting MRB second approver",
                    ncr.getNcrNumber(), type, username);
            return toDTOWithCapaFlag(saved);
        }

        // RETURN_TO_VENDOR / SCRAP: single QA signature, executed right away (as before).
        applyStockMovement(ncr, type, displayName);
        ncr.setStatus(NcrStatus.DISPOSITIONED);
        NonConformanceReport saved = ncrRepository.save(ncr);
        log.info("[NCR] {} dispositioned as {} by {}", ncr.getNcrNumber(), type, username);
        return toDTOWithCapaFlag(saved);
    }

    // ------------------------------------------------------------------------------------
    // Step 2a — MRB second signer approves a USE_AS_IS / REWORK proposal.
    // ------------------------------------------------------------------------------------
    @Override
    @Transactional
    @CacheEvict(value = "dashboardStats", allEntries = true)
    public NcrResponse approveMrb(Long id, MrbDecisionRequest request, Signer signer) {
        String username = signer.username();
        String displayName = signer.displayName();
        requireSigner(username);
        NonConformanceReport ncr = lockOrThrow(id);
        requirePendingMrb(ncr);
        if (username.equalsIgnoreCase(ncr.getDispositionedUsername())) {
            throw new IllegalStateException("MRB needs two different people: " + username
                    + " proposed this disposition and cannot also approve it.");
        }
        requireQaPlusEngineering(ncr, signer);
        if (request == null || isBlank(request.getRemarks())) {
            throw new IllegalArgumentException("MRB approval remarks are required.");
        }

        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.MICROS);
        ncr.setMrbApprovedBy(displayName);
        ncr.setMrbApprovedByUsername(username);
        ncr.setMrbApprovedByRoles(signer.rolesCsv());
        ncr.setMrbApprovedAt(now);
        ncr.setMrbRemarks(request.getRemarks());
        ncr.setMrbApprovalSignatureHash(mrbApprovalHash(ncr));

        applyStockMovement(ncr, ncr.getDispositionType(), displayName);
        ncr.setStatus(NcrStatus.DISPOSITIONED);

        NonConformanceReport saved = ncrRepository.save(ncr);
        log.info("[NCR] {} {} MRB-approved by {} (proposed by {})", ncr.getNcrNumber(),
                ncr.getDispositionType(), username, ncr.getDispositionedUsername());
        return toDTOWithCapaFlag(saved);
    }

    // ------------------------------------------------------------------------------------
    // Step 2b — MRB rejects the proposal: NCR goes back to OPEN, nothing moves in stock.
    // ------------------------------------------------------------------------------------
    @Override
    @Transactional
    public NcrResponse rejectMrb(Long id, MrbDecisionRequest request, Signer signer) {
        String username = signer.username();
        requireSigner(username);
        NonConformanceReport ncr = lockOrThrow(id);
        requirePendingMrb(ncr);
        if (request == null || isBlank(request.getRemarks())) {
            throw new IllegalArgumentException("A reason is required to reject an MRB proposal.");
        }

        String rejected = ncr.getDispositionType() + " proposed by " + ncr.getDispositionedUsername();
        ncr.setMrbRemarks("MRB REJECTED " + rejected + " — by " + username + ": " + request.getRemarks());
        ncr.setStatus(NcrStatus.OPEN);
        ncr.setDispositionType(null);
        ncr.setDispositionRemarks(null);
        ncr.setCustomerConcessionRef(null);
        ncr.setDispositionedBy(null);
        ncr.setDispositionedUsername(null);
        ncr.setDispositionedByRoles(null);
        ncr.setDispositionedAt(null);
        ncr.setDispositionSignatureHash(null);
        ncr.setSignatureVersion(null);

        NonConformanceReport saved = ncrRepository.save(ncr);
        log.info("[NCR] {} MRB proposal ({}) rejected by {}", ncr.getNcrNumber(), rejected, username);
        return toDTOWithCapaFlag(saved);
    }

    // The actual ledger change. Called only once the disposition is fully authorised:
    // straight away for RETURN_TO_VENDOR / SCRAP, after MRB approval for USE_AS_IS / REWORK.
    private void applyStockMovement(NonConformanceReport ncr, DispositionType type, String signerName) {
        // A REJECTED batch may be split across several bins (transferStock). Disposition the
        // NCR quantity across all of them, row by row, each row locked before it is changed.
        List<StockBalance> rows = balanceRepository.findAllByPartIdAndBatchNumberAndStatusOrderByIdAsc(
                ncr.getPartId(), ncr.getBatchNumber(), StockStatus.REJECTED);
        if (rows.isEmpty()) {
            throw noRejectedStock(ncr);
        }
        int remaining = ncr.getQuantity() != null ? ncr.getQuantity() : 0;
        for (StockBalance unlocked : rows) {
            if (remaining <= 0) break;
            StockBalance rejected = balanceRepository.lockById(unlocked.getId())
                    .orElseThrow(() -> noRejectedStock(ncr));
            int qty = Math.min(remaining, rejected.getQuantity());
            if (qty <= 0) continue;
            remaining -= qty;
            applyStockMovementToRow(ncr, type, signerName, rejected, qty);
        }
    }

    private void applyStockMovementToRow(NonConformanceReport ncr, DispositionType type, String signerName,
                                         StockBalance rejected, int qty) {
        String remarks = ncr.getDispositionRemarks();

        switch (type) {
            case RETURN_TO_VENDOR -> {
                // A true exit from the ledger — this stock is genuinely leaving, back to vendor
                rejected.setQuantity(rejected.getQuantity() - qty);
                balanceRepository.save(rejected);
                transactionService.logTransaction(ncr.getPartId(), ncr.getBatchNumber(), "NCR_DISPOSITION",
                        -qty, ncr.getNcrNumber(), type.name() + ": " + remarks);

                // Auto-raise a debit note in procurement-service — only when the batch is traceable to a PO.
                if (ncr.getPoNumber() != null && !ncr.getPoNumber().isBlank()) {
                    Part part = partRepository.findById(ncr.getPartId()).orElse(null);
                    try {
                        inventoryProducer.sendVendorReturnEvent(VendorReturnEvent.builder()
                                .partId(ncr.getPartId())
                                .skuCode(part != null ? part.getSkuCode() : null)
                                .partName(part != null ? part.getName() : null)
                                .batchNumber(ncr.getBatchNumber())
                                .quantity(qty)
                                .ncrNumber(ncr.getNcrNumber())
                                .poNumber(ncr.getPoNumber())
                                .dispositionedBy(signerName)
                                .remarks(remarks)
                                .dispositionedAt(LocalDateTime.now())
                                .build());
                    } catch (Exception ex) {
                        log.warn("[KAFKA] Failed to publish VENDOR_RETURN for NCR {} : {}",
                                ncr.getNcrNumber(), ex.getMessage());
                    }
                }
            }
            case SCRAP -> {
                rejected.setQuantity(rejected.getQuantity() - qty);
                balanceRepository.save(rejected);
                transactionService.logTransaction(ncr.getPartId(), ncr.getBatchNumber(), "NCR_DISPOSITION",
                        -qty, ncr.getNcrNumber(), type.name() + ": " + remarks);
            }
            case USE_AS_IS -> {
                // Accepted under customer concession -> straight to APPROVED.
                moveRejectedTo(ncr, rejected, qty, StockStatus.APPROVED);
                transactionService.logTransaction(ncr.getPartId(), ncr.getBatchNumber(), "NCR_DISPOSITION",
                        0, ncr.getNcrNumber(),
                        "USE_AS_IS (MRB: " + ncr.getDispositionedUsername() + " + " + ncr.getMrbApprovedByUsername()
                                + ", concession " + ncr.getCustomerConcessionRef() + "): " + remarks);
            }
            case REWORK -> {
                // Reworked parts are NOT good yet — they go back to PENDING_QA and must pass
                // inspection again before they can be used.
                moveRejectedTo(ncr, rejected, qty, StockStatus.PENDING_QA);
                transactionService.logTransaction(ncr.getPartId(), ncr.getBatchNumber(), "NCR_DISPOSITION",
                        0, ncr.getNcrNumber(),
                        "REWORK (MRB: " + ncr.getDispositionedUsername() + " + " + ncr.getMrbApprovedByUsername()
                                + ") -> re-inspection: " + remarks);
            }
        }
    }

    // Bucket move REJECTED -> target (APPROVED for USE_AS_IS, PENDING_QA for REWORK).
    // Not a net quantity change, so the caller logs 0 (same convention as QA_DECISION).
    private void moveRejectedTo(NonConformanceReport ncr, StockBalance rejected, int qty, StockStatus target) {
        rejected.setQuantity(rejected.getQuantity() - qty);
        balanceRepository.save(rejected);

        // Match the target bucket at the SAME location, so the stock does not jump bins.
        StockBalance targetUnlocked = balanceRepository
                .findAllByPartIdAndBatchNumberAndStatusOrderByIdAsc(ncr.getPartId(), ncr.getBatchNumber(), target)
                .stream()
                .filter(b -> java.util.Objects.equals(b.getLocation(), rejected.getLocation()))
                .findFirst()
                .orElse(null);
        StockBalance row;
        if (targetUnlocked != null) {
            row = balanceRepository.lockById(targetUnlocked.getId())
                    .orElseThrow(() -> new IllegalStateException(
                            target + " stock row for batch " + ncr.getBatchNumber() + " vanished mid-disposition."));
        } else {
            row = StockBalance.builder()
                    .partId(ncr.getPartId()).batchNumber(ncr.getBatchNumber())
                    .status(target).quantity(0)
                    .location(rejected.getLocation()).expiryDate(rejected.getExpiryDate())
                    .manufacturedAt(rejected.getManufacturedAt()).poNumber(rejected.getPoNumber())
                    .build();
        }
        row.setQuantity(row.getQuantity() + qty);
        balanceRepository.save(row);
    }

    // SHA-256 over everything the QA signer agreed to. Change any field later -> hash no longer matches.
    private String dispositionHash(NonConformanceReport ncr) {
        return new SignaturePayload()
                .put("type", "NCR_DISPOSITION")
                .put("ncrNumber", ncr.getNcrNumber())
                .put("partId", ncr.getPartId())
                .put("batchNumber", ncr.getBatchNumber())
                .put("quantity", ncr.getQuantity())
                .put("dispositionType", ncr.getDispositionType())
                .put("remarks", ncr.getDispositionRemarks())
                .put("customerConcessionRef", ncr.getCustomerConcessionRef())
                .put("signer", ncr.getDispositionedUsername())
                .put("signedAt", ncr.getDispositionedAt())
                .sha256Hex();
    }

    // The approver's hash includes the proposer's hash, so the approval is chained to
    // exactly the proposal that was on screen.
    private String mrbApprovalHash(NonConformanceReport ncr) {
        return new SignaturePayload()
                .put("type", "NCR_MRB_APPROVAL")
                .put("ncrNumber", ncr.getNcrNumber())
                .put("dispositionType", ncr.getDispositionType())
                .put("dispositionSignatureHash", ncr.getDispositionSignatureHash())
                .put("remarks", ncr.getMrbRemarks())
                .put("signer", ncr.getMrbApprovedByUsername())
                .put("signedAt", ncr.getMrbApprovedAt())
                .sha256Hex();
    }

    // AS9100 §8.7 MRB: one signer from QA, the other from Engineering/Manager.
    // Valid pairs: QA proposes + Engineering approves, or Engineering proposes + QA approves.
    // So two MANAGERs (or a MANAGER and an ADMIN) can no longer complete an MRB without QA.
    private void requireQaPlusEngineering(NonConformanceReport ncr, Signer approver) {
        if (ncr.getDispositionedByRoles() == null || ncr.getDispositionedByRoles().isBlank()) {
            throw new IllegalStateException("NCR " + ncr.getNcrNumber() + ": this proposal was made before roles were"
                    + " recorded, so the QA + Engineering rule can't be checked. Reject it and propose again.");
        }
        Set<String> proposerRoles = Signer.parseCsv(ncr.getDispositionedByRoles());
        boolean qaThenEngineering = Signer.isQa(proposerRoles) && approver.isEngineering();
        boolean engineeringThenQa = Signer.isEngineering(proposerRoles) && approver.isQa();
        if (!qaThenEngineering && !engineeringThenQa) {
            String needed = Signer.isQa(proposerRoles)
                    ? "an Engineering / Manager signer (PRODUCTION_ENGINEER, MANAGER or ADMIN)"
                    : "a QA signer (QA_INSPECTOR)";
            throw new IllegalStateException("MRB needs one QA signer and one Engineering / Manager signer. "
                    + "This proposal was made by " + ncr.getDispositionedUsername() + " (" + ncr.getDispositionedByRoles()
                    + "), so it must be approved by " + needed + ".");
        }
    }

    @Override
    public NcrResponse verifySignature(Long id) {
        NonConformanceReport ncr = findOrThrow(id);
        NcrResponse dto = toDTOWithCapaFlag(ncr);
        // Legacy (v1) records were never hashed: report null ("can't verify"), not false ("tampered").
        if (ncr.getSignatureVersion() == null || ncr.getSignatureVersion() < CURRENT_SIGNATURE_VERSION) {
            return dto;
        }
        dto.setDispositionSignatureValid(
                SignaturePayload.matches(dispositionHash(ncr), ncr.getDispositionSignatureHash()));
        if (ncr.getMrbApprovedByUsername() != null) {
            dto.setMrbApprovalSignatureValid(
                    SignaturePayload.matches(mrbApprovalHash(ncr), ncr.getMrbApprovalSignatureHash()));
        }
        return dto;
    }

    private void requirePendingMrb(NonConformanceReport ncr) {
        if (ncr.getStatus() != NcrStatus.PENDING_MRB_APPROVAL) {
            throw new IllegalStateException("NCR " + ncr.getNcrNumber()
                    + " is " + ncr.getStatus() + ", not waiting for MRB approval.");
        }
    }

    private static void requireSigner(String username) {
        if (isBlank(username)) {
            throw new IllegalStateException("No authenticated signer on this request.");
        }
    }

    private static DispositionType parseType(String raw) {
        try {
            return DispositionType.valueOf(raw.trim().toUpperCase());
        } catch (Exception ex) {
            throw new IllegalArgumentException("Unknown disposition type: " + raw);
        }
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private static IllegalStateException noRejectedStock(NonConformanceReport ncr) {
        return new IllegalStateException("No REJECTED stock found for batch " + ncr.getBatchNumber()
                + " — it may have already been dispositioned elsewhere.");
    }

    private NonConformanceReport lockOrThrow(Long id) {
        return ncrRepository.lockById(id)
                .orElseThrow(() -> new ResourceNotFoundException("NCR not found: " + id));
    }

    private NonConformanceReport findOrThrow(Long id) {
        return ncrRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("NCR not found: " + id));
    }
}