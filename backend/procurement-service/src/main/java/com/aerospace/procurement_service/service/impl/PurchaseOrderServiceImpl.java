package com.aerospace.procurement_service.service.impl;

import com.aerospace.procurement_service.dto.POApprovalActionRequest;
import com.aerospace.procurement_service.dto.POApprovalHistoryDTO;
import com.aerospace.procurement_service.dto.POLineItemDTO;
import com.aerospace.procurement_service.dto.PurchaseOrderRequest;
import com.aerospace.procurement_service.dto.PurchaseOrderResponse;
import com.aerospace.procurement_service.entity.POLineItem;
import com.aerospace.procurement_service.entity.POStatus;
import com.aerospace.procurement_service.entity.PurchaseOrder;
import com.aerospace.procurement_service.entity.PurchaseRequisition;
import com.aerospace.procurement_service.entity.Quotation;
import com.aerospace.procurement_service.entity.RequestForQuotation;
import com.aerospace.procurement_service.entity.Supplier;
import com.aerospace.procurement_service.exception.ResourceNotFoundException;
import com.aerospace.procurement_service.mapper.PurchaseOrderMapper;
import com.aerospace.procurement_service.repository.OrganizationProfileRepository;
import com.aerospace.procurement_service.repository.PurchaseOrderRepository;
import com.aerospace.common.approval.ApprovalEngine;
import com.aerospace.common.approval.ApprovalHistory;
import com.aerospace.common.approval.ApprovalOutcome;
import com.aerospace.common.numbering.DocumentSequenceService;
import com.aerospace.procurement_service.service.ExportLicenceService;
import com.aerospace.procurement_service.service.PurchaseOrderService;
import com.aerospace.procurement_service.service.SupplierService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class PurchaseOrderServiceImpl implements PurchaseOrderService {

    private static final String MODULE = "PURCHASE_ORDER";
    // PUR-BR-005: same supplier + at least one shared item, still open, within this window
    private static final int DUPLICATE_WINDOW_DAYS = 3;

    private final PurchaseOrderRepository poRepository;
    private final SupplierService supplierService;
    private final PurchaseOrderMapper poMapper;
    private final ApprovalEngine approvalEngine;
    private final DocumentSequenceService documentSequenceService;
    private final com.aerospace.procurement_service.event.producer.ProcurementEventPublisher eventPublisher;
    private final com.aerospace.procurement_service.repository.PurchaseRequisitionRepository purchaseRequisitionRepository;
    private final com.aerospace.procurement_service.service.ScarService scarService;
    private final com.aerospace.procurement_service.client.InventoryClient inventoryClient;
    private final ExportLicenceService exportLicenceService;
    private final OrganizationProfileRepository orgProfileRepository;

    @org.springframework.beans.factory.annotation.Value("${procurement.po.require-pr-origin:true}")
    private boolean requirePrOrigin;


    @Transactional
    public PurchaseOrderResponse createPurchaseOrder(PurchaseOrderRequest request) {
        // PUR-BR-002-ORIGIN: every PO must trace back to an approved PR, unless the
        // tenant has explicitly configured this rule off.
        if (request.getPurchaseRequisitionId() == null) {
            if (requirePrOrigin) {
                throw new IllegalStateException(
                        "PUR-BR-002: Purchase Orders must originate from an approved Purchase Requisition. " +
                                "Set procurement.po.require-pr-origin=false to allow direct POs.");
            }
        } else {
            com.aerospace.procurement_service.entity.PurchaseRequisition sourcePr = purchaseRequisitionRepository
                    .findById(request.getPurchaseRequisitionId())
                    .orElseThrow(() -> new IllegalArgumentException(
                            "Purchase Requisition not found: " + request.getPurchaseRequisitionId()));
            if (sourcePr.getStatus() == com.aerospace.procurement_service.entity.PRStatus.CANCELLED) {
                throw new IllegalStateException(
                        "Cannot raise a PO from cancelled Purchase Requisition " + sourcePr.getPrNumber() + ".");
            }
            if (sourcePr.getStatus() == com.aerospace.procurement_service.entity.PRStatus.PENDING_APPROVAL) {
                throw new IllegalStateException("PUR-BR-002: Purchase Requisition " + sourcePr.getPrNumber()
                        + " is still awaiting approval — approve it before raising a PO.");
            }
        }

        // 1. Fetch the supplier and validate ASL / AVL / Trade Compliance in one pass
        Supplier supplier = supplierService.getSupplierById(request.getSupplierId());
        validateSupplierAslCompliance(supplier);
        String exportSummary = validatePoLinesAndExportControl(request, supplier);

        // 2. Map the request to an Entity
        PurchaseOrder po = poMapper.toEntity(request);

        // 3. Set server-controlled data (Things the user shouldn't send)
        po.setSupplier(supplier);
        po.setOrderDate(LocalDateTime.now());
        po.setStatus(POStatus.DRAFT);
                // ARC-BR-006: PO numbers are always system-generated via the document sequence, never ad hoc
        po.setPoNumber(documentSequenceService.generate("PO"));
        po.setSourcePurchaseRequisitionId(request.getPurchaseRequisitionId());
        po.setExportControlSummary(exportSummary);

        // 4. Calculate total amount by looping through line items
        BigDecimal totalAmount = BigDecimal.ZERO;
        int totalQty = 0;
        if (po.getItems() != null) {
            for (POLineItem item : po.getItems()) {
                // The POLineItem entity has a @PrePersist method to calculate its own total,
                // but we need the sum of all items for the main PO document.
                BigDecimal lineTotal = item.getUnitPrice().multiply(BigDecimal.valueOf(item.getQuantity()));
                item.setTotalPrice(lineTotal); // Ensure it's set
                totalAmount = totalAmount.add(lineTotal);
                totalQty += item.getQuantity() != null ? item.getQuantity() : 0;
            }
        }
        po.setTotalAmount(totalAmount);
        reserveLicenceIfPresent(po, totalQty, totalAmount, supplier);

        // PUR-BR-005: non-blocking duplicate-PO warning
        String duplicateWarning = findDuplicateWarning(supplier.getId(), po);

        // 5. Save to database
        PurchaseOrder savedPo = poRepository.save(po);

        // 6. Convert back to a response DTO for the frontend
        PurchaseOrderResponse response = poMapper.toDTO(savedPo);
        response.setDuplicateWarning(duplicateWarning);
        return response;
    }

    private String findDuplicateWarning(Long supplierId, PurchaseOrder newPo) {
        LocalDateTime cutoff = LocalDateTime.now().minusDays(DUPLICATE_WINDOW_DAYS);
        List<String> newSkus = newPo.getItems() == null ? List.of() :
                newPo.getItems().stream().map(POLineItem::getSkuCode).toList();

        boolean duplicateExists = poRepository.findAll().stream()
                .filter(existing -> existing.getSupplier() != null && existing.getSupplier().getId().equals(supplierId))
                .filter(existing -> existing.getStatus() != POStatus.CANCELLED && existing.getStatus() != POStatus.CLOSED)
                .filter(existing -> existing.getOrderDate() != null && existing.getOrderDate().isAfter(cutoff))
                .anyMatch(existing -> existing.getItems() != null && existing.getItems().stream()
                        .anyMatch(line -> newSkus.contains(line.getSkuCode())));

        return duplicateExists
                ? "PUR-BR-005: Warning: an open PO already exists for this supplier with an overlapping item within the last "
                        + DUPLICATE_WINDOW_DAYS + " days."
                : null;
    }

    @Override
    public java.util.List<PurchaseOrderResponse> getAllPurchaseOrders() {
        return poRepository.findAll().stream()
                .map(poMapper::toDTO)
                .collect(java.util.stream.Collectors.toList());
    }

    // Statuses after which a PO can no longer be affected by an engineering change.
    private static final java.util.Set<String> CLOSED_PO_STATUSES =
            java.util.Set.of("RECEIVED", "CLOSED", "CANCELLED", "REJECTED");

    @Override
    @Transactional(readOnly = true)
    public java.util.List<com.aerospace.procurement_service.dto.OpenPoForSkuDTO> findOpenPurchaseOrdersContainingSku(String skuCode) {
        if (skuCode == null || skuCode.isBlank()) return java.util.List.of();
        String sku = skuCode.trim();
        return getAllPurchaseOrders().stream()
                .filter(po -> po.getStatus() == null || !CLOSED_PO_STATUSES.contains(po.getStatus()))
                .filter(po -> po.getItems() != null && po.getItems().stream()
                        .anyMatch(i -> i.getSkuCode() != null && sku.equalsIgnoreCase(i.getSkuCode().trim())))
                .map(po -> com.aerospace.procurement_service.dto.OpenPoForSkuDTO.builder()
                        .poNumber(po.getPoNumber())
                        .status(po.getStatus())
                        .build())
                .toList();
    }

    @Transactional
    @Override
    public PurchaseOrderResponse updatePOStatus(Long id, POStatus status) {
        // Locked — same double-click/race concern as approve()/reject() below.
        PurchaseOrder po = poRepository.lockById(id)
                .orElseThrow(() -> new ResourceNotFoundException("PO not found with id " + id));

        // The approval chain has its own dedicated endpoints — this generic endpoint must not
        // be used to bypass PUR-BR-001/PUR-BR-002.
        if (status == POStatus.DRAFT || status == POStatus.PENDING_APPROVAL
                || status == POStatus.APPROVED || status == POStatus.REJECTED) {
            throw new IllegalArgumentException(
                    "Use /submit, /approve or /reject to move a PO into " + status + " — not this endpoint.");
        }
        if (status == POStatus.SENT_TO_VENDOR && po.getStatus() != POStatus.APPROVED) {
            throw new IllegalArgumentException(
                    "PO must be APPROVED before it can be sent to the vendor (current: " + po.getStatus() + ").");
        }
        // Every other transition was previously unguarded — a raw API call (or a race with
        // the UI's own state) could cancel a RECEIVED/CLOSED order, or jump straight from
        // DRAFT to RECEIVED, skipping SENT_TO_VENDOR entirely.
        if (status == POStatus.CANCELLED && po.getStatus() != POStatus.SENT_TO_VENDOR) {
            throw new IllegalArgumentException(
                    "Only a PO that has been sent to the vendor can be cancelled (current: " + po.getStatus() + ").");
        }
        if (status == POStatus.RECEIVED) {
            // Marking RECEIVED by hand made applyMaterialReceipt ignore the later GRN events
            // (it only accepts SENT_TO_VENDOR / PARTIALLY_RECEIVED), so received qty, on-time
            // delivery and the supplier scorecard were never updated.
            throw new IllegalArgumentException(
                    "A PO is marked received automatically when a GRN is formed from its Material Receipt — "
                            + "record the Material Receipt and form the GRN instead.");
        }
        if (status == POStatus.PARTIALLY_RECEIVED || status == POStatus.CLOSED) {
            // PARTIALLY_RECEIVED is only ever set automatically from a real Material
            // Receipt/GRN (see applyMaterialReceipt) and CLOSED has no workflow that
            // produces it yet — neither is a valid manual transition through this endpoint.
            throw new IllegalArgumentException(status + " cannot be set manually through this endpoint.");
        }

        if (status == POStatus.SENT_TO_VENDOR && po.getExportLicenceId() != null) {
            exportLicenceService.assertValidForDispatch(po.getExportLicenceId());
        }
        if (status == POStatus.CANCELLED && po.getExportLicenceId() != null) {
            exportLicenceService.releaseQuotaForPo(
                    po.getExportLicenceId(), po.getLicenceQtyReserved(), po.getLicenceValueReserved());
            po.setLicenceQtyReserved(0);
            po.setLicenceValueReserved(BigDecimal.ZERO);
        }

        po.setStatus(status);
        PurchaseOrder saved = poRepository.save(po);

        if (status == POStatus.SENT_TO_VENDOR) {
            com.aerospace.procurement_service.event.PurchaseOrderCreatedEvent event = com.aerospace.procurement_service.event.PurchaseOrderCreatedEvent.builder()
                    .purchaseOrderId(saved.getId())
                    .poNumber(saved.getPoNumber())
                    .supplierName(saved.getSupplier().getName())
                    .supplierEmail(saved.getSupplier().getEmail())
                    .totalAmount(saved.getTotalAmount() != null ? saved.getTotalAmount().doubleValue() : 0.0)
                    .currency(saved.getCurrency())
                    .expectedDeliveryDate(saved.getDeliveryDate())
                    .build();
            eventPublisher.publishPOCreatedEvent(event);
        }

        return poMapper.toDTO(saved);
    }

    @Transactional
    @Override
    public PurchaseOrderResponse submitForApproval(Long id) {
        PurchaseOrder po = poRepository.lockById(id)
                .orElseThrow(() -> new ResourceNotFoundException("PO not found with id " + id));

        if (po.getStatus() != POStatus.DRAFT) {
            throw new IllegalArgumentException("Only a DRAFT PO can be submitted for approval (current: " + po.getStatus() + ").");
        }

        // Re-verify ASL compliance at submission time in case certification expired while PO was in DRAFT
        validateSupplierAslCompliance(po.getSupplier());

        // Only bump the version on a RESUBMISSION (i.e. a prior chain already exists for this PO —
        // it was rejected). The very first submission keeps the PO's initial documentVersion (1).
        boolean hasPriorSubmission = !approvalEngine.getHistory(MODULE, id).isEmpty();
        if (hasPriorSubmission) {
            po.setDocumentVersion(po.getDocumentVersion() + 1);
        }
        int version = po.getDocumentVersion();

        List<ApprovalHistory> chain = approvalEngine.submitForApproval(MODULE, id, po.getTotalAmount(), version);

        if (chain.isEmpty()) {
            // Doc step 2: no qualifying band → auto-approve, no chain needed
            po.setStatus(POStatus.APPROVED);
            po.setCurrentApprovalLevel(null);
            return poMapper.toDTO(poRepository.save(po));
        }

        po.setStatus(POStatus.PENDING_APPROVAL);
        po.setCurrentApprovalLevel(chain.get(0).getApprovalLevel());

        return poMapper.toDTO(poRepository.save(po));
    }

    @Transactional
    @Override
    public PurchaseOrderResponse approve(Long id, POApprovalActionRequest request, String approverUsername, List<String> approverRoles) {
        // Row-locked, same as submitForApproval() — without this, two concurrent approve
        // clicks (double-click, or two approvers racing) can both pass the PENDING_APPROVAL
        // check before either writes back, corrupting currentApprovalLevel/status.
        PurchaseOrder po = poRepository.lockById(id)
                .orElseThrow(() -> new ResourceNotFoundException("PO not found with id " + id));

        if (po.getStatus() != POStatus.PENDING_APPROVAL || po.getCurrentApprovalLevel() == null) {
            throw new IllegalArgumentException("PO is not awaiting approval (current: " + po.getStatus() + ").");
        }

        ApprovalOutcome outcome = approvalEngine.approve(
                MODULE, id, approverUsername, new HashSet<>(approverRoles), request.getRemarks(), po.getCreatedBy());

        if (outcome.status() == ApprovalOutcome.Status.FULLY_APPROVED) {
            // Last qualifying level cleared → fully approved
            po.setStatus(POStatus.APPROVED);
            po.setCurrentApprovalLevel(null);
        } else {
            po.setCurrentApprovalLevel(outcome.nextLevel());
        }

        return poMapper.toDTO(poRepository.save(po));
    }

    @Transactional
    @Override
    public PurchaseOrderResponse reject(Long id, POApprovalActionRequest request, String approverUsername, List<String> approverRoles) {
        // Row-locked for the same reason as approve() above.
        PurchaseOrder po = poRepository.lockById(id)
                .orElseThrow(() -> new ResourceNotFoundException("PO not found with id " + id));

        if (po.getStatus() != POStatus.PENDING_APPROVAL || po.getCurrentApprovalLevel() == null) {
            throw new IllegalArgumentException("PO is not awaiting approval (current: " + po.getStatus() + ").");
        }
        if (request.getRemarks() == null || request.getRemarks().isBlank()) {
            throw new IllegalArgumentException("PUR-BR-002: Rejection remarks are mandatory.");
        }

        approvalEngine.reject(MODULE, id, approverUsername, new HashSet<>(approverRoles), request.getRemarks());

        // PUR-BR-002/PUR-BR-003: rejection resets the PO to Draft; a full resubmission is required
        po.setStatus(POStatus.DRAFT);
        po.setCurrentApprovalLevel(null);

        return poMapper.toDTO(poRepository.save(po));
    }

    @Transactional
    @Override
    public PurchaseOrderResponse updatePurchaseOrder(Long id, PurchaseOrderRequest request) {
        PurchaseOrder po = poRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("PO not found with id " + id));

        if (po.getStatus() != POStatus.DRAFT) {
            throw new IllegalArgumentException("Only a DRAFT PO can be edited (current: " + po.getStatus() + "). Reject it back to Draft first if needed.");
        }

        Supplier supplier = supplierService.getSupplierById(request.getSupplierId());
        validateSupplierAslCompliance(supplier);
        String exportSummary = validatePoLinesAndExportControl(request, supplier);

        if (po.getExportLicenceId() != null) {
            exportLicenceService.releaseQuotaForPo(
                    po.getExportLicenceId(), po.getLicenceQtyReserved(), po.getLicenceValueReserved());
            po.setLicenceQtyReserved(0);
            po.setLicenceValueReserved(BigDecimal.ZERO);
            po.setExportLicenceNumber(null);
        }

        po.setSupplier(supplier);
        po.setDeliveryDate(request.getDeliveryDate());
        po.setCurrency(request.getCurrency());
        po.setRemarks(request.getRemarks());
        po.setShipToName(request.getShipToName());
        po.setShipToAddress(request.getShipToAddress());
        po.setShipToState(request.getShipToState());
        po.setShipToStateCode(request.getShipToStateCode());
        po.setPaymentTerms(request.getPaymentTerms());
        po.setPayment(request.getPayment());
        po.setDeliveryTerms(request.getDeliveryTerms());
        po.setExciseDuty(request.getExciseDuty());
        po.setTermsAndConditions(request.getTermsAndConditions());
        po.setRequireCoc(request.getRequireCoc() == null || request.getRequireCoc());
        po.setRequireCounterfeitPrevention(request.getRequireCounterfeitPrevention() == null || request.getRequireCounterfeitPrevention());
        po.setRequireRightOfAccess(request.getRequireRightOfAccess() == null || request.getRequireRightOfAccess());
        po.setRequireRecordRetention(request.getRequireRecordRetention() == null || request.getRequireRecordRetention());
        po.setMinShelfLifePercent(request.getMinShelfLifePercent());
        po.setFlowDownNotes(request.getFlowDownNotes());
        po.setExportLicenceId(request.getExportLicenceId());
        po.setEndUserName(request.getEndUserName());
        po.setEndUserCountry(request.getEndUserCountry() != null && !request.getEndUserCountry().isBlank()
                ? request.getEndUserCountry().trim().toUpperCase() : null);
        po.setEndUseStatement(request.getEndUseStatement());
        po.setExportControlSummary(exportSummary);

        // Replace line items wholesale — orphanRemoval on PurchaseOrder.items deletes the old rows
        po.getItems().clear();
        BigDecimal totalAmount = BigDecimal.ZERO;
        int totalQty = 0;
        if (request.getItems() != null) {
            for (POLineItemDTO dto : request.getItems()) {
                POLineItem item = poMapper.toLineItemEntity(dto, po);
                BigDecimal lineTotal = item.getUnitPrice().multiply(BigDecimal.valueOf(item.getQuantity()));
                item.setTotalPrice(lineTotal);
                po.getItems().add(item);
                totalAmount = totalAmount.add(lineTotal);
                totalQty += item.getQuantity() != null ? item.getQuantity() : 0;
            }
        }
        po.setTotalAmount(totalAmount);
        reserveLicenceIfPresent(po, totalQty, totalAmount, supplier);

        return poMapper.toDTO(poRepository.save(po));
    }

    @Transactional
    @Override
    public void deletePurchaseOrder(Long id) {
        PurchaseOrder po = poRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("PO not found with id " + id));

        if (po.getStatus() != POStatus.DRAFT) {
            throw new IllegalArgumentException("Only a DRAFT PO can be deleted (current: " + po.getStatus() + ").");
        }
        boolean everSubmitted = !approvalEngine.getHistory(MODULE, id).isEmpty();
        if (everSubmitted) {
            throw new IllegalArgumentException(
                    "This PO has approval history and can't be deleted outright — it's preserved for audit. Leave it in Draft or edit it instead.");
        }
        if (po.getExportLicenceId() != null) {
            exportLicenceService.releaseQuotaForPo(
                    po.getExportLicenceId(), po.getLicenceQtyReserved(), po.getLicenceValueReserved());
        }
        poRepository.delete(po);
    }

    @Transactional
    @Override
    public PurchaseOrderResponse closePurchaseOrder(Long id, String actor, String remarks) {
        PurchaseOrder po = poRepository.lockById(id)
                .orElseThrow(() -> new ResourceNotFoundException("PO not found with id " + id));
        if (po.getStatus() != POStatus.RECEIVED && po.getStatus() != POStatus.PARTIALLY_RECEIVED) {
            throw new IllegalStateException("Only a RECEIVED or PARTIALLY_RECEIVED PO can be formally closed (current: "
                    + po.getStatus() + ").");
        }
        po.setStatus(POStatus.CLOSED);
        po.setClosedBy(actor);
        po.setClosedAt(LocalDateTime.now());
        po.setClosureRemarks(remarks != null && !remarks.isBlank() ? remarks.trim() : null);
        return poMapper.toDTO(poRepository.save(po));
    }

    @Override
    public List<POApprovalHistoryDTO> getApprovalHistory(Long id) {
        return approvalEngine.getHistory(MODULE, id).stream()
                .sorted(Comparator.comparingInt(ApprovalHistory::getDocumentVersion).reversed()
                        .thenComparingInt(ApprovalHistory::getApprovalLevel))
                .map(poMapper::toApprovalHistoryDTO)
                .collect(Collectors.toList());
    }

    @Transactional
    @Override
    public PurchaseOrderResponse resyncApprovalStatus(Long id) {
        PurchaseOrder po = poRepository.lockById(id)
                .orElseThrow(() -> new ResourceNotFoundException("PO not found with id " + id));

        List<ApprovalHistory> liveRows = approvalEngine.getHistory(MODULE, id).stream()
                .filter(h -> h.getDocumentVersion() == po.getDocumentVersion())
                .toList();

        if (liveRows.isEmpty()) {
            // No chain for this version — nothing to resync against, leave status untouched.
            return poMapper.toDTO(po);
        }

        boolean anyRejected = liveRows.stream()
                .anyMatch(r -> r.getStatus() == com.aerospace.common.approval.ApprovalActionStatus.REJECTED);
        boolean allApproved = liveRows.stream()
                .allMatch(r -> r.getStatus() == com.aerospace.common.approval.ApprovalActionStatus.APPROVED);

        if (anyRejected) {
            po.setStatus(POStatus.DRAFT);
            po.setCurrentApprovalLevel(null);
        } else if (allApproved) {
            po.setStatus(POStatus.APPROVED);
            po.setCurrentApprovalLevel(null);
        } else {
            // Lowest level that hasn't cleared yet is where the chain is really sitting.
            int liveLevel = liveRows.stream()
                    .filter(r -> r.getStatus() != com.aerospace.common.approval.ApprovalActionStatus.APPROVED)
                    .mapToInt(ApprovalHistory::getApprovalLevel)
                    .min().orElseThrow();
            po.setStatus(POStatus.PENDING_APPROVAL);
            po.setCurrentApprovalLevel(liveLevel);
        }

        log.warn("[ADMIN-RESYNC] PO {} status resynced to {} (level {}) from its own approval history",
                po.getPoNumber(), po.getStatus(), po.getCurrentApprovalLevel());
        return poMapper.toDTO(poRepository.save(po));
    }

    // Checks BUY/MAKE_OR_BUY, part-level AVL, and Step 5B ITAR/EAR cross-border licence rule in one pass per SKU.
    private String validatePoLinesAndExportControl(PurchaseOrderRequest request, Supplier supplier) {
        if (request.getMinShelfLifePercent() != null
                && (request.getMinShelfLifePercent() < 0 || request.getMinShelfLifePercent() > 100)) {
            throw new IllegalArgumentException("Minimum remaining shelf life % must be between 0 and 100.");
        }
        if (request.getItems() == null) return null;
        java.util.Set<String> checked = new java.util.HashSet<>();
        java.util.List<String> controlledNotes = new java.util.ArrayList<>();
        for (com.aerospace.procurement_service.dto.POLineItemDTO line : request.getItems()) {
            String sku = line.getSkuCode();
            if (sku == null || sku.isBlank() || !checked.add(sku.trim().toUpperCase())) continue;
            java.util.Map<String, Object> part = inventoryClient.getPartBySku(sku.trim());
            inventoryClient.assertPurchasable(part, sku.trim());
            Object pid = part.get("id");
            if (pid instanceof Number n) {
                inventoryClient.assertSupplierOnAvl(n.longValue(), supplier.getId(),
                        supplier.getName() + " (" + supplier.getVendorCode() + ")", sku.trim());
            }
            boolean isControlled = Boolean.TRUE.equals(part.get("exportControlled"));
            String regime = part.get("exportControlRegime") != null ? part.get("exportControlRegime").toString() : "NONE";
            String code = part.get("eccnOrUsmlCode") != null ? part.get("eccnOrUsmlCode").toString() : null;
            if (isControlled || "ITAR".equalsIgnoreCase(regime) || "EAR".equalsIgnoreCase(regime)) {
                controlledNotes.add(regime + ": " + sku.trim() + (code != null && !code.isBlank() ? " [" + code + "]" : ""));
            }
        }
        if (controlledNotes.isEmpty()) return null;

        String summary = String.join("; ", controlledNotes);
        String orgCountry = orgProfileRepository.findAll().stream().findFirst()
                .map(com.aerospace.procurement_service.entity.OrganizationProfile::getCountry).orElse(null);
        String suppCountry = supplier.getCountry();
        boolean crossBorder = orgCountry != null && !orgCountry.isBlank()
                && suppCountry != null && !suppCountry.isBlank()
                && !orgCountry.trim().equalsIgnoreCase(suppCountry.trim());
        if (crossBorder && request.getExportLicenceId() == null) {
            throw new IllegalStateException("Export Control Block: Cross-border PO to " + supplier.getName()
                    + " (" + suppCountry + ") contains controlled items (" + summary
                    + ") — attach an active Export Licence / TAA.");
        }
        return summary;
    }

    private void reserveLicenceIfPresent(PurchaseOrder po, int totalQty, BigDecimal totalAmount, Supplier supplier) {
        if (po.getExportLicenceId() == null) {
            po.setExportLicenceNumber(null);
            po.setLicenceQtyReserved(0);
            po.setLicenceValueReserved(BigDecimal.ZERO);
            return;
        }
        String destCountry = po.getEndUserCountry() != null && !po.getEndUserCountry().isBlank()
                ? po.getEndUserCountry() : supplier.getCountry();
        com.aerospace.procurement_service.entity.ExportLicence lic = exportLicenceService.reserveQuotaForPo(
                po.getExportLicenceId(), totalQty, totalAmount, destCountry);
        po.setExportLicenceNumber(lic.getLicenceNumber());
        po.setLicenceQtyReserved(totalQty);
        po.setLicenceValueReserved(totalAmount);
    }

    @Transactional
    @Override
    public void createDraftPOFromStockLow(com.aerospace.procurement_service.event.StockLowEvent event) {
        if ("MAKE".equalsIgnoreCase(event.getProcurementType())) {
            log.info("[PO] Part {} is a MAKE item — no auto PO raised.", event.getSkuCode());
            return;
        }
        Supplier defaultSupplier = firstCertifiedSupplier();
        if (defaultSupplier == null) {
            log.warn("Cannot create draft PO automatically because no certified suppliers exist!");
            return;
        }

        PurchaseOrder po = new PurchaseOrder();
        po.setSupplier(defaultSupplier);
        po.setOrderDate(LocalDateTime.now());
        po.setDeliveryDate(LocalDateTime.now().plusDays(7));
        po.setStatus(POStatus.DRAFT);
        po.setPoNumber(documentSequenceService.generate("PO"));
        po.setCurrency("USD");
        po.setRemarks("AUTO-RAISED: low stock alert for " + event.getPartName()
                + " — verify price before submitting.");

        POLineItem item = new POLineItem();
        item.setPurchaseOrder(po);
        // The real SKU, not the display name — a wrong code here fails GRN receipt later.
        item.setSkuCode(event.getSkuCode() != null ? event.getSkuCode() : event.getPartName());
        item.setQuantity(event.getReorderLevel() * 2);
        item.setUnitPrice(BigDecimal.ZERO); // unknown at auto-raise time — officer fills the real price
        item.setTotalPrice(BigDecimal.ZERO);
        item.setUom("PCS");

        po.setItems(java.util.List.of(item));
        po.setTotalAmount(item.getTotalPrice());

        poRepository.save(po);
        log.info("📢 [PROCUREMENT AUTO] Successfully created draft PO: {} for Part: {}", po.getPoNumber(), event.getPartName());
    }

    // ── AUTO-RAISE PO FOR WORK-ORDER SHORTAGE ────────────────────────────────
    // Kafka-driven, like createDraftPOFromStockLow above — this repo has no
    // cross-service REST calls anywhere, so the "which supplier" decision either
    // comes from the part's preferredSupplierId (carried on the event) or falls
    // back to the same first-certified-supplier heuristic already used for
    // low-stock auto-drafting.
    @Transactional
    @Override
    public void createDraftPOFromShortage(com.aerospace.procurement_service.event.MaterialShortageEvent event) {
        Supplier supplier = null;
        if (event.getPreferredSupplierId() != null) {
            try {
                Supplier preferred = supplierService.getSupplierById(event.getPreferredSupplierId());
                if ("CERTIFIED".equalsIgnoreCase(preferred.getCertificationStatus()) && preferred.isActive()) {
                    supplier = preferred;
                } else {
                    log.warn("Preferred supplier {} for part {} is not CERTIFIED/active — falling back",
                            event.getPreferredSupplierId(), event.getSkuCode());
                }
            } catch (Exception ex) {
                log.warn("Preferred supplier {} not found for part {} — falling back: {}",
                        event.getPreferredSupplierId(), event.getSkuCode(), ex.getMessage());
            }
        }
        if (supplier == null) {
            supplier = firstCertifiedSupplier();
        }
        if (supplier == null) {
            log.warn("Cannot auto-raise PO for WO {} shortage — no certified supplier available for part {}",
                    event.getWoNumber(), event.getSkuCode());
            return;
        }

        PurchaseOrder po = new PurchaseOrder();
        po.setSupplier(supplier);
        po.setOrderDate(LocalDateTime.now());
        po.setDeliveryDate(LocalDateTime.now().plusDays(7));
        po.setStatus(POStatus.DRAFT);
        po.setPoNumber(documentSequenceService.generate("PO"));
        po.setCurrency("USD");
        po.setRemarks("AUTO-RAISED: shortage for WO " + event.getWoNumber()
                + " — verify price before submitting.");
        po.setSourceWorkOrderId(event.getWorkOrderId());
        po.setSourceWoNumber(event.getWoNumber());

        POLineItem item = new POLineItem();
        item.setPurchaseOrder(po);
        item.setSkuCode(event.getSkuCode());
        item.setQuantity(event.getShortfallQty());
        item.setUnitPrice(BigDecimal.ZERO);
        item.setTotalPrice(BigDecimal.ZERO);
        item.setUom("PCS");

        po.setItems(java.util.List.of(item));
        po.setTotalAmount(item.getTotalPrice());

        poRepository.save(po);
        log.info("📢 [PROCUREMENT AUTO] Created draft PO {} for WO {} shortage on part {} (qty {})",
                po.getPoNumber(), event.getWoNumber(), event.getSkuCode(), event.getShortfallQty());
    }

    // ── APPLY QA OUTCOME TO PO LINE ITEM ─────────────────────────────────────
    // Kafka-driven, like the two auto-raise handlers above — closes the loop so a
    // PO's line shows how much of what was received actually passed QA.
    @Transactional
    @Override
    public void applyQaOutcome(com.aerospace.procurement_service.event.QAStatusChangedEvent event) {
        if (event.getPoNumber() == null || event.getPoNumber().isBlank()) {
            return; // not traceable to a PO (e.g. manual stock add) — nothing to update
        }

        PurchaseOrder po = poRepository.lockByPoNumber(event.getPoNumber()).orElse(null);
        if (po == null) {
            log.warn("QA outcome for PO {} — no matching purchase order found", event.getPoNumber());
            return;
        }

        POLineItem line = po.getItems().stream()
                .filter(i -> i.getSkuCode().equals(event.getSkuCode()))
                .findFirst()
                .orElse(null);
        if (line == null) {
            log.warn("QA outcome for PO {} — no line item for SKU {}", event.getPoNumber(), event.getSkuCode());
            return;
        }

        // Idempotency guard against Kafka redelivery: the event carries no dedicated unique
        // id, so batchNumber is used as the de-dup key — inventory-service publishes exactly
        // one QA-decision event per batch transition (see PartServiceImpl.decideBatch), so a
        // redelivery of the same message carries the same batchNumber and is safely skipped.
        String eventRef = event.getBatchNumber() != null ? "QA:" + event.getBatchNumber() : null;
        if (eventRef != null && line.getAppliedEventRefs().contains(eventRef)) {
            log.warn("QA outcome for PO {} line {} — batch {} already applied, skipping duplicate (redelivery?)",
                    event.getPoNumber(), event.getSkuCode(), event.getBatchNumber());
            return;
        }

        // Split quantities drive this directly rather than branching on newStatus — a
        // PARTIALLY_APPROVED decision moves both buckets in the same event.
        int approvedQty = event.getApprovedQty() != null ? event.getApprovedQty() : 0;
        int rejectedQty = event.getRejectedQty() != null ? event.getRejectedQty() : 0;
        if (approvedQty > 0) {
            line.setAcceptedQuantity((line.getAcceptedQuantity() != null ? line.getAcceptedQuantity() : 0) + approvedQty);
        }
        if (rejectedQty > 0) {
            line.setRejectedQuantity((line.getRejectedQuantity() != null ? line.getRejectedQuantity() : 0) + rejectedQty);
            line.setNcrNumber(event.getNcrNumber());
        }
        if (eventRef != null) {
            line.getAppliedEventRefs().add(eventRef);
        }
        poRepository.save(po);
        log.info("📢 [PROCUREMENT] Applied QA outcome {} (approved {}, rejected {}) to PO {} line {}",
                event.getNewStatus(), approvedQty, rejectedQty, event.getPoNumber(), event.getSkuCode());

        // Supplier quality loop: any rejection raises a SCAR (idempotent per NCR+batch)
        // and re-scores the supplier — which may auto-suspend it from the ASL.
        if (po.getSupplier() != null) {
            if (rejectedQty > 0) {
                scarService.createAutoScarIfNeeded(po.getSupplier(), po.getPoNumber(), event.getSkuCode(),
                        event.getBatchNumber(), event.getNcrNumber(), rejectedQty);
            } else {
                scarService.recalculateScorecard(po.getSupplier().getId());
            }
        }
    }

    @Override
    @Transactional
    public void applyMaterialReceipt(com.aerospace.procurement_service.event.MaterialReceivedEvent event) {
        PurchaseOrder po = poRepository.lockByPoNumber(event.getPoNumber()).orElse(null);
        if (po == null) {
            log.warn("Material receipt for PO {} — no matching purchase order found", event.getPoNumber());
            return;
        }
        // Goods shouldn't normally arrive before a PO clears approval/is sent — but if they
        // do (or the PO was cancelled/closed), don't let a receipt silently resurrect it.
        if (po.getStatus() != POStatus.SENT_TO_VENDOR && po.getStatus() != POStatus.PARTIALLY_RECEIVED) {
            log.warn("Material receipt for PO {} ignored — PO is currently {} (expected SENT_TO_VENDOR/PARTIALLY_RECEIVED)",
                    event.getPoNumber(), po.getStatus());
            return;
        }

        POLineItem line = po.getItems().stream()
                .filter(i -> i.getSkuCode().equals(event.getSkuCode()))
                .findFirst()
                .orElse(null);
        if (line == null) {
            log.warn("Material receipt for PO {} — no line item for SKU {}", event.getPoNumber(), event.getSkuCode());
            return;
        }

        // Idempotency guard against Kafka redelivery: inventory-service publishes exactly one
        // MaterialReceivedEvent per line item per GRN (see MaterialReceivedEvent javadoc), so
        // grnNumber is a safe de-dup key — a redelivery of the same message carries the same
        // grnNumber and is skipped instead of double-counting the receipt.
        String eventRef = event.getGrnNumber() != null ? "GRN:" + event.getGrnNumber() : null;
        if (eventRef != null && line.getAppliedEventRefs().contains(eventRef)) {
            log.warn("Material receipt for PO {} line {} — GRN {} already applied, skipping duplicate (redelivery?)",
                    event.getPoNumber(), event.getSkuCode(), event.getGrnNumber());
            return;
        }

        int updatedReceived = (line.getReceivedQuantity() != null ? line.getReceivedQuantity() : 0) + event.getQuantityReceived();
        line.setReceivedQuantity(updatedReceived);
        if (eventRef != null) {
            line.getAppliedEventRefs().add(eventRef);
        }
        // Over-receipt (more delivered than ordered) is a real-world variance, not an error —
        // flagged here for visibility, same tolerance-not-block philosophy as invoice matching.
        if (updatedReceived > line.getQuantity()) {
            log.warn("PO {} line {} received {} against an ordered quantity of {} — over-receipt variance",
                    event.getPoNumber(), event.getSkuCode(), updatedReceived, line.getQuantity());
        }

        boolean allLinesFullyReceived = po.getItems().stream()
                .allMatch(i -> (i.getReceivedQuantity() != null ? i.getReceivedQuantity() : 0) >= i.getQuantity());
        po.setStatus(allLinesFullyReceived ? POStatus.RECEIVED : POStatus.PARTIALLY_RECEIVED);

        // On-time delivery is judged once, by the FIRST GRN against this PO: on/before
        // the delivery date (compared by calendar day) counts as on time.
        boolean firstReceipt = po.getFirstReceivedAt() == null;
        if (firstReceipt) {
            LocalDateTime now = LocalDateTime.now();
            po.setFirstReceivedAt(now);
            if (po.getDeliveryDate() != null) {
                po.setOnTimeDelivery(!now.toLocalDate().isAfter(po.getDeliveryDate().toLocalDate()));
            }
        }

        poRepository.save(po);
        if (po.getSupplier() != null) {
            scarService.recalculateScorecard(po.getSupplier().getId()); // OTD% + received units for PPM
        }
        log.info("📢 [PROCUREMENT] Applied material receipt (GRN {}) to PO {} line {} — received {}/{} — PO status now {}",
                event.getGrnNumber(), event.getPoNumber(), event.getSkuCode(), updatedReceived, line.getQuantity(), po.getStatus());
    }

    private Supplier firstCertifiedSupplier() {
        return supplierService.getAllSuppliers().stream()
                .filter(s -> "CERTIFIED".equalsIgnoreCase(s.getCertificationStatus()) && s.isActive()
                        && !s.isAslSuspended())
                .findFirst()
                .orElse(null);
    }

    @Override
    @Transactional
    public void createFromAwardedQuotation(PurchaseRequisition pr, RequestForQuotation rfq, Quotation winner) {
        // The awarded-quotation path used to skip every gate that a manual PO goes through.
        // Apply the same ASL, MAKE/BUY and part-AVL checks here.
        validateSupplierAslCompliance(winner.getSupplier());
        if (pr.getSkuCode() != null && !pr.getSkuCode().isBlank()) {
            java.util.Map<String, Object> part = inventoryClient.getPartBySku(pr.getSkuCode().trim());
            inventoryClient.assertPurchasable(part, pr.getSkuCode().trim());
        }
        inventoryClient.assertSupplierOnAvl(pr.getPartId(), winner.getSupplier().getId(),
                winner.getSupplier().getName() + " (" + winner.getSupplier().getVendorCode() + ")",
                pr.getSkuCode() != null ? pr.getSkuCode() : String.valueOf(pr.getPartId()));
        PurchaseOrder po = new PurchaseOrder();
        po.setSupplier(winner.getSupplier());
        po.setOrderDate(LocalDateTime.now());
        po.setDeliveryDate(LocalDateTime.now().plusDays(winner.getLeadTimeDays()));
        po.setStatus(POStatus.DRAFT);
        po.setPoNumber(documentSequenceService.generate("PO"));
        po.setCurrency("USD");
        po.setRemarks("Raised from awarded RFQ " + rfq.getRfqNumber());
        po.setSourceWorkOrderId(pr.getSourceWorkOrderId());
        po.setSourceWoNumber(pr.getSourceWoNumber());
        po.setSourcePurchaseRequisitionId(pr.getId());
        po.setSourceRfqId(rfq.getId());
        po.setSourceQuotationId(winner.getId());

        POLineItem item = new POLineItem();
        item.setPurchaseOrder(po);
        item.setSkuCode(pr.getSkuCode());
        item.setQuantity(rfq.getQuantity());
        item.setUnitPrice(winner.getUnitPrice());
        item.setTotalPrice(winner.getTotalPrice());
        item.setUom("PCS");

        po.setItems(java.util.List.of(item));
        po.setTotalAmount(item.getTotalPrice());

        poRepository.save(po);
        log.info("📢 [PROCUREMENT] Created real PO {} from awarded RFQ {} — supplier {}, price {}",
                po.getPoNumber(), rfq.getRfqNumber(), winner.getSupplier().getName(), winner.getUnitPrice());
    }

    // A supplier must never see a PO that hasn't actually been issued to them yet —
    // DRAFT/PENDING_APPROVAL/APPROVED are still internal. Once it's left SENT_TO_VENDOR
    // it stays visible (PARTIALLY_RECEIVED/RECEIVED/CLOSED/CANCELLED all imply it was sent).
    private static final List<POStatus> NOT_YET_SENT =
            List.of(POStatus.DRAFT, POStatus.PENDING_APPROVAL, POStatus.APPROVED, POStatus.REJECTED);

    @Override
    public List<PurchaseOrderResponse> getForSupplier(Long supplierId) {
        return poRepository.findBySupplier_IdOrderByOrderDateDesc(supplierId).stream()
                .filter(po -> !NOT_YET_SENT.contains(po.getStatus()))
                .map(poMapper::toDTO)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<java.util.Map<String, Object>> getMrpSupply() {
        List<java.util.Map<String, Object>> out = new java.util.ArrayList<>();
        for (PurchaseOrder po : poRepository.findAll()) {
            if (po.getStatus() == null || CLOSED_PO_STATUSES.contains(po.getStatus().name()) || po.getItems() == null) continue;
            for (POLineItem line : po.getItems()) {
                int ordered = line.getQuantity() != null ? line.getQuantity() : 0;
                int received = line.getReceivedQuantity() != null ? line.getReceivedQuantity() : 0;
                int openQty = Math.max(0, ordered - received);
                if (openQty <= 0) continue;
                java.util.Map<String, Object> item = new java.util.LinkedHashMap<>();
                item.put("poNumber", po.getPoNumber());
                item.put("status", po.getStatus().name());
                item.put("skuCode", line.getSkuCode());
                item.put("openQuantity", openQty);
                item.put("expectedDate", po.getDeliveryDate() != null ? po.getDeliveryDate().toLocalDate() : null);
                out.add(item);
            }
        }
        // Open purchase requisitions are firm supply too (e.g. converted MRP planned orders):
        // without them every MRP re-run re-plans the same shortage and raises a duplicate PR.
        // PO_RAISED requisitions are excluded — their quantity is already on the PO line above.
        for (com.aerospace.procurement_service.entity.PurchaseRequisition pr : purchaseRequisitionRepository.findAll()) {
            if (pr.getStatus() == null
                    || pr.getStatus() == com.aerospace.procurement_service.entity.PRStatus.PO_RAISED
                    || pr.getStatus() == com.aerospace.procurement_service.entity.PRStatus.CANCELLED) continue;
            int qty = pr.getQuantityNeeded() != null ? pr.getQuantityNeeded() : 0;
            if (qty <= 0 || pr.getSkuCode() == null) continue;
            java.util.Map<String, Object> item = new java.util.LinkedHashMap<>();
            item.put("prNumber", pr.getPrNumber());
            item.put("status", pr.getStatus().name());
            item.put("skuCode", pr.getSkuCode());
            item.put("openQuantity", qty);
            item.put("expectedDate", pr.getRequiredByDate() != null ? pr.getRequiredByDate().toLocalDate() : null);
            out.add(item);
        }
        return out;
    }

    /**
     * Enforces AS9100 / ISO 9001 Approved Supplier List (ASL) compliance before creating,
     * updating, or submitting a Purchase Order. Blocks uncertified, deactivated, or
     * certification-expired suppliers.
     *
     * A missing expiry date is treated as "not tracked" (allowed) rather than "expired", so
     * suppliers created before expiry dates were recorded are not suddenly locked out of POs.
     */
    private void validateSupplierAslCompliance(Supplier supplier) {
        java.time.LocalDate today = java.time.LocalDate.now();
        if (!"CERTIFIED".equalsIgnoreCase(supplier.getCertificationStatus())) {
            throw new IllegalStateException("ASL Block: Cannot create/submit PO for an uncertified supplier ("
                    + supplier.getVendorCode() + ").");
        }
        if (!supplier.isActive()) {
            throw new IllegalStateException("ASL Block: Cannot create/submit PO for a deactivated supplier ("
                    + supplier.getVendorCode() + ").");
        }
        if (supplier.getConfirmationStatus()
                != com.aerospace.procurement_service.entity.SupplierConfirmationStatus.CONFIRMED) {
            throw new IllegalStateException("ASL Block: Supplier " + supplier.getName()
                    + " has not been CONFIRMED by QA / authority (current: " + supplier.getConfirmationStatus() + ").");
        }
        if (supplier.isAslSuspended()) {
            throw new IllegalStateException("ASL Block: Supplier " + supplier.getName()
                    + " is AUTO-SUSPENDED for quality risk (defect PPM " + supplier.getDefectPpm()
                    + "). Close its open SCARs and lift the suspension before issuing new POs.");
        }
        if (supplier.getCertificationExpiryDate() != null
                && supplier.getCertificationExpiryDate().isBefore(today)) {
            throw new IllegalStateException("ASL Block: Supplier " + supplier.getName()
                    + " AS9100 certification expired on " + supplier.getCertificationExpiryDate() + ".");
        }
        if ("EXPIRED".equalsIgnoreCase(supplier.getIso9001Status())
                || (supplier.getIso9001ExpiryDate() != null
                    && supplier.getIso9001ExpiryDate().isBefore(today))) {
            throw new IllegalStateException("ASL Block: Supplier " + supplier.getName()
                    + " ISO 9001 certification is expired.");
        }
        if ("EXPIRED".equalsIgnoreCase(supplier.getNadcapStatus())
                || (supplier.getNadcapExpiryDate() != null
                    && supplier.getNadcapExpiryDate().isBefore(today))) {
            throw new IllegalStateException("ASL Block: Supplier " + supplier.getName()
                    + " NADCAP accreditation is expired"
                    + (supplier.getNadcapExpiryDate() != null ? " (expired " + supplier.getNadcapExpiryDate() + ")" : "")
                    + ".");
        }
        if (supplier.isItarRegistered() && supplier.getItarRegistrationExpiry() != null
                && supplier.getItarRegistrationExpiry().isBefore(today)) {
            throw new IllegalStateException("ASL Block: Supplier " + supplier.getName()
                    + " DDTC ITAR registration expired on " + supplier.getItarRegistrationExpiry() + ".");
        }
    }
}
