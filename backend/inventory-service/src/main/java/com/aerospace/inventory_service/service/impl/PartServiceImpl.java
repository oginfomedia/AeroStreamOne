package com.aerospace.inventory_service.service.impl;

import com.aerospace.inventory_service.dto.*;
import com.aerospace.inventory_service.entity.*;
import com.aerospace.inventory_service.event.*;
import com.aerospace.inventory_service.event.producer.InventoryProducer;
import com.aerospace.inventory_service.exception.ResourceNotFoundException;
import com.aerospace.inventory_service.mapper.PartMapper;
import com.aerospace.inventory_service.repository.*;
import com.aerospace.common.numbering.DocumentSequenceService;
import com.aerospace.common.rules.RuleEngine;
import com.aerospace.inventory_service.service.LocationService;
import com.aerospace.inventory_service.service.PartService;
import com.aerospace.inventory_service.service.LlpPolicyHelper;
import com.aerospace.inventory_service.service.OutTimeService;
import com.aerospace.inventory_service.service.TransactionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.cache.annotation.CacheEvict;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.math.BigDecimal;

@Service
@RequiredArgsConstructor
@Slf4j
public class PartServiceImpl implements PartService {

    private final PartRepository partRepository;
    private final StockBalanceRepository balanceRepository;
    private final TransactionService transactionService;
    private final PartMapper mapper;
    private final UomConversionRepository uomRepository;
    private final InventoryProducer inventoryProducer;
    private final DocumentSequenceService documentSequenceService;
    private final NcrRepository ncrRepository;
    private final LocationService locationService;
    private final MaterialIssueRecordRepository materialIssueRecordRepository;
    private final RuleEngine ruleEngine;
    private final StockSerialRepository serialRepository;
    private final LlpUsageLogRepository llpUsageLogRepository;
    private final OutTimeService outTimeService;

    // ── CREATE PART ──────────────────────────────────────────────────────────
    // Kafka: PART_CREATED → notification-service logs "New Part Registered"

    @Override
    @Transactional
    @CacheEvict(value = "dashboardStats", allEntries = true)
    public PartResponseDTO createPart(PartRequestDTO dto) {
        if (partRepository.findBySkuCode(dto.getSerialNumber()).isPresent()) {
            throw new RuntimeException("Part with this SKU/Serial already exists");
        }
        // New parts fall back to the entity defaults (batchRequired=true, others false) when unset
        validateItemMasterRules(
             dto.getBatchRequired() != null ? dto.getBatchRequired() : true,
             dto.getSerialRequired() != null ? dto.getSerialRequired() : false,
             dto.getExpiryTracking() != null ? dto.getExpiryTracking() : false,
             dto.getShelfLifeDays(),
             dto.getLifeLimited() != null ? dto.getLifeLimited() : false,
             dto.getLifeLimitHours(),
             dto.getLifeLimitCycles(),
             dto.getLifeLimitDays(),
             dto.getOutTimeTracked() != null ? dto.getOutTimeTracked() : false,
             dto.getMaxOutTimeMinutes(),
             dto.getMinStock(), dto.getReorderLevel(), dto.getMaxStock()
        );
        Part part = mapper.toEntity(dto);
        normalizeAndValidateExportControl(part);
        validateSerialEffectivity(part.getEffectivitySerialFrom(), part.getEffectivitySerialTo());
        Part saved = partRepository.save(part);

        try {
            inventoryProducer.sendCreatedEvent(
                PartCreatedEvent.builder()
                    .partId(saved.getId())
                    .partName(saved.getName())
                    .id(saved.getId())           // legacy field
                    .name(saved.getName())       // legacy field
                    .serialNumber(dto.getSerialNumber()) // legacy field
                    .batchNumber("")
                    .initialQuantity(0)
                    .reorderLevel(saved.getReorderLevel() != null ? saved.getReorderLevel() : 0)
                    .location("")
                    .createdBy("System")
                    .build()
            );
        } catch (Exception ex) {
            log.warn("[KAFKA] PART_CREATED publish failed for partId={}: {}", saved.getId(), ex.getMessage());
        }

        return mapper.toDTO(saved);
    }

    // ── GET BY ID ────────────────────────────────────────────────────────────

    @Override
    public PartResponseDTO getById(Long id) {
        Part part = partRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Part not found with ID: " + id));
        return mapWithLiveStock(part, StockStatus.APPROVED);
    }

    @Override
    public PartResponseDTO getBySkuCode(String skuCode) {
        Part part = partRepository.findBySkuCode(skuCode)
                .orElseThrow(() -> new ResourceNotFoundException("Part not found with SKU: " + skuCode));
        return mapWithLiveStock(part, StockStatus.APPROVED);
    }

    // ── ADD STOCK (inward-from-grn) ──────────────────────────────────────────
    // Kafka: STOCK_RECEIVED → notification-service logs "Stock Received"

    @Override
    @Transactional
    @CacheEvict(value = "dashboardStats", allEntries = true)
    public PartResponseDTO addStock(Long id, int quantity, String ignoredManualBatchNumber, String loc,
                                    LocalDateTime manufacturedAt, LocalDateTime expiryDate,
                                    String ignoredManualGrnNumber, String challanNumber,
                                    String supplierName, String transportName,
                                    Integer inspectionQty, String poNumber,
                                    String heatLotNumber, List<String> serialNumbers) {
        Part part = partRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Part not found"));

        if (quantity <= 0) {
            throw new IllegalArgumentException("Received quantity must be greater than zero.");
        }
        if (expiryDate == null && manufacturedAt != null && part.getShelfLifeDays() != null) {
            expiryDate = manufacturedAt.plusDays(part.getShelfLifeDays());
        }
        if (part.isExpiryTracking() && expiryDate == null) {
            throw new IllegalArgumentException(
                    "ITM-BR-003: Expiry date (or Manufactured Date with Shelf Life) is required for this item (expiry tracking enabled).");
        }
        if (part.isExpiryTracking() && !expiryDate.isAfter(LocalDateTime.now())) {
            throw new IllegalArgumentException(
                    "ITM-BR-003: Cannot receive already-expired material (expiry: " + expiryDate.toLocalDate() + ").");
        }
        if (loc != null && !loc.isBlank()) {
            locationService.assertActive(loc);
        }

        // GRN-FR-001: the GRN number is always system-generated — manual/free-text numbers are ignored.
        String systemGrnNumber = documentSequenceService.generate("GRN");
        // GRN-FR-004: batch number is always system-generated too — every physical receipt
        // (whether from a PO/GRN or a manual stock intake) becomes its own distinct lot.
        // Manual/free-text batch numbers are never accepted, same philosophy as the GRN number above.
        String batch = documentSequenceService.generate("BATCH");

        // GRN-FR-003: route to the QC bucket only when the item actually requires inspection;
        // otherwise the received stock is available immediately.
        StockStatus targetStatus = part.isQcRequired() ? StockStatus.PENDING_QA : StockStatus.APPROVED;

        // The batch number is freshly generated above, so every receipt always becomes its
        // own new StockBalance row — no merge-lookup against an existing batch is needed.
        StockBalance balance = StockBalance.builder()
                .partId(id).batchNumber(batch)
                .status(targetStatus).quantity(quantity)
                .build();
        balance.setLocation(loc);
        balance.setManufacturedAt(manufacturedAt);
        balance.setExpiryDate(expiryDate);
        if (poNumber != null && !poNumber.isBlank()) {
            balance.setPoNumber(poNumber);
        }
        balanceRepository.save(balance);
        // Starts the batch's freezer clock (IN_FREEZER, 0 min exposed) for out-time-tracked parts.
        outTimeService.initializeForBatch(part, batch);

        List<String> assignedSerials = List.of();
        if (part.isSerialRequired()) {
            assignedSerials = createSerialsForReceipt(
                    part, quantity, batch, systemGrnNumber, loc,
                    poNumber, manufacturedAt, expiryDate,
                    targetStatus == StockStatus.APPROVED ? SerialStatus.APPROVED : SerialStatus.PENDING_QA,
                    heatLotNumber, serialNumbers);
        }

        // Build GRN traceability remark (Step 1+2 of GRN flow)
        String grnRemark = buildGrnRemark(systemGrnNumber, challanNumber, supplierName, transportName,
                quantity, inspectionQty, targetStatus);
        transactionService.logTransaction(id, batch, "GRN_RECEIPT", quantity, systemGrnNumber, grnRemark);

        try {
            inventoryProducer.sendStockReceivedEvent(
                StockReceivedEvent.builder()
                    .partId(id)
                    .partName(part.getName())
                    .batchNumber(batch)
                    .quantityReceived(quantity)
                    .supplier("GRN")
                    .location(loc != null ? loc : "")
                    .receivedBy("System")
                    .skuCode(part.getSkuCode())
                    .poNumber(poNumber)
                    .qcRequired(part.isQcRequired())
                    .sourceType("GRN")
                    .unitPrice(part.getUnitPrice())
                    .uom(part.getUom())
                    .partRevision(part.getRevision())
                    .build()
            );
        } catch (Exception ex) {
            log.warn("[KAFKA] STOCK_RECEIVED publish failed for partId={}: {}", id, ex.getMessage());
        }

        if (targetStatus == StockStatus.APPROVED) {
            checkAndPublishLowStock(part, totalApprovedStock(id), batch, loc);
        }

        // A non-QC item is accepted at GRN without a QA decision, so no QA_STATUS_CHANGED event
        // would ever reach procurement and the PO line's acceptedQuantity would stay 0 — putting
        // every vendor invoice for it on VARIANCE_HOLD in 3-way match. Publish the same acceptance
        // event a QA approval sends (approvedQty = received qty), after commit so a rolled-back
        // receipt is never reported. The fresh batch number keeps procurement's de-dup key unique.
        if (targetStatus == StockStatus.APPROVED && poNumber != null && !poNumber.isBlank()) {
            QAStatusChangedEvent autoAccepted = QAStatusChangedEvent.builder()
                    .partId(id)
                    .partName(part.getName())
                    .batchNumber(batch)
                    .newStatus("APPROVED")
                    .decision("APPROVED")
                    .status("APPROVED")
                    .inspectorName("Auto-accepted (QC not required)")
                    .location(loc != null ? loc : "")
                    .remarks("Accepted at GRN " + systemGrnNumber + " — item is not QC-controlled")
                    .batchExpired(false)
                    .expiryDate(expiryDate != null ? expiryDate.toString() : "")
                    .poNumber(poNumber)
                    .skuCode(part.getSkuCode())
                    .quantity(quantity)
                    .approvedQty(quantity)
                    .rejectedQty(0)
                    .build();
            Runnable publish = () -> {
                try {
                    inventoryProducer.sendQAStatusChangedEvent(autoAccepted);
                } catch (Exception ex) {
                    log.warn("[KAFKA] auto-accept QA_STATUS_CHANGED publish failed for partId={} batch={}: {}",
                            id, batch, ex.getMessage());
                }
            };
            if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
                org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                        new org.springframework.transaction.support.TransactionSynchronization() {
                            @Override
                            public void afterCommit() {
                                publish.run();
                            }
                        });
            } else {
                publish.run();
            }
        }

        PartResponseDTO response = mapper.toDTO(part);
        response.setQuantity(balance.getQuantity());
        response.setBatchNumber(batch);
        response.setLocation(loc);
        response.setManufacturedAt(manufacturedAt);
        response.setExpiryDate(expiryDate);
        response.setStatus(targetStatus.name());
        response.setGrnNumber(systemGrnNumber);
        if (!assignedSerials.isEmpty()) {
            response.setCreatedSerialNumbers(assignedSerials);
        }
        return response;
    }

    // ── ISSUE TO PRODUCTION ──────────────────────────────────────────────────
    // Kafka: MATERIAL_ISSUED + (optionally) STOCK_LOW

    @Override
    @Transactional
    public PartResponseDTO issueToProduction(Long id, int quantity, String batch,
                                              Long workOrderId, String woNumber, Long lineItemId) {
        Part part = partRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Part not found"));

        if (quantity <= 0) {
            throw new IllegalArgumentException("Issue quantity must be greater than zero.");
        }

        List<StockBalance> candidates;
        if (batch != null && !batch.isBlank()) {
            // Explicit batch requested — issue only from that one batch, no FIFO
            // spillover (e.g. a traceability requirement pinned to a specific batch).
            List<StockBalance> batchBalances = balanceRepository.findAllByPartIdAndBatchNumberAndStatusOrderByIdAsc(id, batch, StockStatus.APPROVED);
            if(batchBalances.isEmpty()) {
                throw new IllegalStateException("No APPROVED stock for batch: "+ batch);
            }
            for (StockBalance bb : batchBalances) {
                if (bb.getQuantity() != null && bb.getQuantity() > 0) {
                    assertNotExpired(bb);
                    outTimeService.assertWithinOutTime(part, bb.getBatchNumber());
                }
            }
            candidates = batchBalances;

        } else {
            // FIFO: consume the oldest non-expired APPROVED batches first.
            candidates = balanceRepository.findAllBalancesByPart(id).stream()
                    .filter(b -> b.getStatus() == StockStatus.APPROVED
                            && b.getQuantity() != null && b.getQuantity() > 0
                            && !isExpired(b)
                            && !outTimeService.isOutTimeExpired(part, b.getBatchNumber()))
                    .sorted(java.util.Comparator.comparing(StockBalance::getId))
                    .toList();
        }

        int totalAvailable = candidates.stream()
                .mapToInt(b -> b.getQuantity() != null ? b.getQuantity() : 0)
                .sum();
        if (totalAvailable < quantity) {
            throw new IllegalStateException("Insufficient non-expired approved stock: requested " + quantity
                    + ", available " + totalAvailable
                    + (batch != null && !batch.isBlank() ? " in batch " + batch : " across all non-expired APPROVED batches"));
        }

        int remainingToIssue = quantity;
        List<java.util.Map.Entry<StockBalance, Integer>> allocations = new java.util.ArrayList<>();
        for (StockBalance b : candidates) {
            if (remainingToIssue <= 0) break;
            int take = Math.min(remainingToIssue, b.getQuantity());
            allocations.add(java.util.Map.entry(b, take));
            remainingToIssue -= take;
        }

        IssueLoopResult result = deductAndBuildLines(id, allocations,
                candidates.size() > 1 ? "FIFO — part of a " + quantity + "-unit issue" : "Material Issued",
                part.isSerialRequired(), null, woNumber != null && !woNumber.isBlank() ? woNumber : "Production");

        return finalizeIssuance(id, part, quantity, result, workOrderId, woNumber, lineItemId,
                "Production", "System");
    }

    // Explicit multi-batch allocation — shares the deduct/log/record loop and the
    // MaterialIssueRecord/Kafka/response tail with issueToProduction above; only how
    // the (StockBalance, quantity) pairs are resolved differs.
    @Override
    @Transactional
    public PartResponseDTO issueToProductionWithAllocation(Long id, List<BatchAllocationRequest> requestedAllocations,
                                                            Long workOrderId, String woNumber, Long lineItemId,
                                                            String issuedTo, String issuedBy) {
        Part part = partRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Part not found"));

        if (requestedAllocations == null || requestedAllocations.isEmpty()) {
            throw new IllegalArgumentException("At least one batch allocation is required.");
        }

        List<java.util.Map.Entry<StockBalance, Integer>> allocations = new java.util.ArrayList<>();
        Map<String, java.util.ArrayDeque<StockSerial>> explicitSerialsByBatch = new java.util.HashMap<>();
        Set<Long> seenSerialIds = new java.util.HashSet<>();
        int totalQuantity = 0;
        for (BatchAllocationRequest alloc : requestedAllocations) {
            if (alloc.getQuantity() == null || alloc.getQuantity() <= 0) {
                throw new IllegalArgumentException(
                        "Allocation quantity must be greater than zero for batch " + alloc.getBatchNumber());
            }
            // A batch can legitimately hold APPROVED stock in more than one row (split across
            // locations by a bin-to-bin transfer) — sum across all of them and spread the
            // deduction across whichever rows actually have quantity, instead of assuming the
            // first row found (which may be an emptied-out one) has enough on its own.
            List<StockBalance> balances = balanceRepository
                    .findAllByPartIdAndBatchNumberAndStatusOrderByIdAsc(id, alloc.getBatchNumber(), StockStatus.APPROVED);

            if(balances.isEmpty()){
                throw new IllegalStateException("No APPROVED stock for batch: "+ alloc.getBatchNumber());
            }

            for (StockBalance b : balances) {
                if (b.getQuantity() != null && b.getQuantity() > 0) {
                    assertNotExpired(b);
                    outTimeService.assertWithinOutTime(part, b.getBatchNumber());
                }
            }

            int availableForBatch = balances.stream()
                    .mapToInt(b -> b.getQuantity() != null ? b.getQuantity() : 0)
                    .sum();
            if (availableForBatch < alloc.getQuantity()) {
                throw new IllegalStateException("Requested " + alloc.getQuantity() + " from batch "
                        + alloc.getBatchNumber() + " but only " + availableForBatch + " is APPROVED and available.");
            }

            if (part.isSerialRequired()) {
                List<String> reqSns = alloc.getSerialNumbers() != null
                        ? alloc.getSerialNumbers().stream().filter(s -> s != null && !s.isBlank()).map(String::trim).toList()
                        : List.of();
                if (reqSns.size() != alloc.getQuantity()) {
                    throw new IllegalArgumentException(
                            "Part " + part.getSkuCode() + " is serial-tracked: select exactly "
                            + alloc.getQuantity() + " serial number(s) from batch " + alloc.getBatchNumber() + ".");
                }
                java.util.ArrayDeque<StockSerial> batchQueue = explicitSerialsByBatch
                        .computeIfAbsent(alloc.getBatchNumber(), k -> new java.util.ArrayDeque<>());
                for (String sn : reqSns) {
                    StockSerial ss = serialRepository.findByPartIdAndSerialNumberIgnoreCase(id, sn)
                            .orElseThrow(() -> new IllegalArgumentException("Serial number not found: " + sn));
                    if (!alloc.getBatchNumber().equals(ss.getBatchNumber())) {
                        throw new IllegalArgumentException("Serial " + sn + " does not belong to batch " + alloc.getBatchNumber() + ".");
                    }
                    if (ss.getStatus() != SerialStatus.APPROVED) {
                        throw new IllegalStateException("Serial " + sn + " is not APPROVED (current: " + ss.getStatus() + ").");
                    }
                    if (ss.getExpiryDate() != null && !ss.getExpiryDate().isAfter(LocalDateTime.now())) {
                        throw new IllegalStateException("Serial " + sn + " is expired and cannot be issued.");
                    }
                    LlpPolicyHelper.assertLlpNotExpired(part, ss);
                    if (!seenSerialIds.add(ss.getId())) {
                        throw new IllegalArgumentException("Duplicate serial number selected: " + sn);
                    }
                    batchQueue.add(ss);
                }
            }

            int remaining = alloc.getQuantity();
            for (StockBalance b : balances) {
                if (remaining <= 0) break;
                int have = b.getQuantity() != null ? b.getQuantity() : 0;
                if (have <= 0) continue;
                int take = Math.min(remaining, have);
                allocations.add(java.util.Map.entry(b, take));
                remaining -= take;
            }
            totalQuantity += alloc.getQuantity();
        }

        String resolvedIssuedTo = issuedTo != null && !issuedTo.isBlank() ? issuedTo : "Production";
        String orderRef = woNumber != null && !woNumber.isBlank() ? woNumber : resolvedIssuedTo;
        IssueLoopResult result = deductAndBuildLines(id, allocations, "Manual multi-batch allocation",
                part.isSerialRequired(), explicitSerialsByBatch, orderRef);

        return finalizeIssuance(id, part, totalQuantity, result, workOrderId, woNumber, lineItemId,
                resolvedIssuedTo,
                issuedBy != null && !issuedBy.isBlank() ? issuedBy : "System");
    }

    // Shared by both issuance paths: deducts each (balance, amount) pair, logs a
    // PRODUCTION_ISSUE transaction per batch touched, and builds the structured
    // MaterialIssueRecordLine rows for the printable receipt.
    private record IssueLoopResult(String batchSummary, String lastLocation,
                                   List<MaterialIssueRecordLine> issueLines,
                                   List<StockSerial> issuedSerials,
                                   String serialNumbersSummary,
                                   String heatLotSummary) {}

    private IssueLoopResult deductAndBuildLines(Long partId, List<java.util.Map.Entry<StockBalance, Integer>> allocations,
                                                 String multiBatchTransactionLabel, boolean serialRequired,
                                                 Map<String, java.util.ArrayDeque<StockSerial>> explicitSerialsByBatch,
                                                 String orderRef) {
        StringBuilder batchSummary = new StringBuilder();
        String lastLocation = null;
        List<MaterialIssueRecordLine> issueLines = new java.util.ArrayList<>();
        List<StockSerial> issuedSerials = new java.util.ArrayList<>();
        java.util.LinkedHashSet<String> allSerialNames = new java.util.LinkedHashSet<>();
        java.util.LinkedHashSet<String> allHeatLots = new java.util.LinkedHashSet<>();
        boolean multiBatch = allocations.size() > 1;
        // LLP Hard Stop: needed so FIFO auto-pick skips life-expired serials and explicit picks are re-checked.
        Part partForLlp = partRepository.findById(partId).orElse(null);

        for (java.util.Map.Entry<StockBalance, Integer> alloc : allocations) {
            StockBalance unlocked = alloc.getKey();
            int take = alloc.getValue();

            // Re-fetch under a pessimistic write lock immediately before mutating, and
            // re-validate against the freshly-locked value — closes the race where a
            // concurrent issue/reservation against the same row already consumed stock
            // this method's earlier (unlocked) read of `candidates`/`allocations` never saw.
            StockBalance b = balanceRepository.lockById(unlocked.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Stock balance not found: " + unlocked.getId()));
            assertNotExpired(b);
            outTimeService.assertWithinOutTime(partForLlp, b.getBatchNumber());
            int available = b.getQuantity() != null ? b.getQuantity() : 0;
            if (available < take) {
                throw new IllegalStateException("Concurrent stock change detected: batch " + b.getBatchNumber()
                        + " now has only " + available + " available (needed " + take + ").");
            }

            b.setQuantity(available - take);
            balanceRepository.save(b);
            lastLocation = b.getLocation();

            List<String> serialsForLine = List.of();
            java.util.LinkedHashSet<String> heatLotsForLine = new java.util.LinkedHashSet<>();
            if (serialRequired) {
                List<StockSerial> taken = new java.util.ArrayList<>();
                java.util.ArrayDeque<StockSerial> queue = explicitSerialsByBatch != null
                        ? explicitSerialsByBatch.get(b.getBatchNumber())
                        : null;
                if (queue != null && !queue.isEmpty()) {
                    for (int i = 0; i < take && !queue.isEmpty(); i++) {
                        taken.add(queue.pollFirst());
                    }
                } else {
                    List<StockSerial> candidates = serialRepository
                            .findByPartIdAndBatchNumberAndStatusOrderByIdAsc(partId, b.getBatchNumber(), SerialStatus.APPROVED)
                            .stream()
                            .filter(s -> b.getLocation() == null || java.util.Objects.equals(s.getLocation(), b.getLocation()))
                            .filter(s -> !LlpPolicyHelper.isLifeExpired(partForLlp, s))
                            .toList();
                    if (candidates.size() < take) {
                        candidates = serialRepository.findByPartIdAndBatchNumberAndStatusOrderByIdAsc(
                                partId, b.getBatchNumber(), SerialStatus.APPROVED)
                                .stream()
                                .filter(s -> !LlpPolicyHelper.isLifeExpired(partForLlp, s))
                                .toList();
                    }
                    taken.addAll(candidates.stream().limit(take).toList());
                }
                if (taken.size() != take) {
                    throw new IllegalStateException("Insufficient APPROVED serial numbers in batch "
                            + b.getBatchNumber() + " (needed " + take + ", found " + taken.size() + ").");
                }
                LocalDateTime now = LocalDateTime.now();
                for (StockSerial ss : taken) {
                    LlpPolicyHelper.assertLlpNotExpired(partForLlp, ss);
                    ss.setStatus(SerialStatus.ISSUED);
                    ss.setIssuedAt(now);
                    ss.setIssuedToOrderRef(orderRef);
                    if (ss.getHeatLotNumber() != null && !ss.getHeatLotNumber().isBlank()) {
                        heatLotsForLine.add(ss.getHeatLotNumber().trim());
                    }
                }
                serialRepository.saveAll(taken);
                issuedSerials.addAll(taken);
                serialsForLine = taken.stream().map(StockSerial::getSerialNumber).toList();
                allSerialNames.addAll(serialsForLine);
                allHeatLots.addAll(heatLotsForLine);
            }

            transactionService.logTransaction(partId, b.getBatchNumber(), "PRODUCTION_ISSUE", -take, null,
                    multiBatch ? "Material Issued (" + multiBatchTransactionLabel + ")" : "Material Issued");

            if (batchSummary.length() > 0) batchSummary.append(", ");
            batchSummary.append(b.getBatchNumber()).append(":").append(take);

            issueLines.add(MaterialIssueRecordLine.builder()
                    .batchNumber(b.getBatchNumber())
                    .quantityTaken(take)
                    .location(b.getLocation())
                    .manufacturedAt(b.getManufacturedAt())
                    .expiryDate(b.getExpiryDate())
                    .serialNumbers(serialsForLine.isEmpty() ? null : String.join(", ", serialsForLine))
                    .heatLotNumber(heatLotsForLine.isEmpty() ? null : String.join(", ", heatLotsForLine))
                    .build());
        }
        return new IssueLoopResult(
                batchSummary.toString(),
                lastLocation,
                issueLines,
                issuedSerials,
                allSerialNames.isEmpty() ? null : String.join(", ", allSerialNames),
                allHeatLots.isEmpty() ? null : String.join(", ", allHeatLots));
    }

    // Shared tail: persist the MaterialIssueRecord, publish MaterialIssuedEvent +
    // (optionally) StockLowEvent, and build the response DTO.
    private PartResponseDTO finalizeIssuance(Long id, Part part, int totalQuantity, IssueLoopResult result,
                                              Long workOrderId, String woNumber, Long lineItemId,
                                              String issuedTo, String issuedBy) {
        MaterialIssueRecord issueRecord = MaterialIssueRecord.builder()
                .issueNumber(documentSequenceService.generate("ISS"))
                .partId(id)
                .partName(part.getName())
                .totalQuantityIssued(totalQuantity)
                .workOrderId(workOrderId)
                .woNumber(woNumber)
                .lineItemId(lineItemId)
                .issuedTo(issuedTo)
                .issuedBy(issuedBy)
                .build();
        for (MaterialIssueRecordLine line : result.issueLines()) {
            line.setMaterialIssueRecord(issueRecord);
        }
        issueRecord.setLines(result.issueLines());
        final MaterialIssueRecord savedIssueRecord = materialIssueRecordRepository.save(issueRecord);

        if (result.issuedSerials() != null && !result.issuedSerials().isEmpty()) {
            result.issuedSerials().forEach(s -> s.setIssueRecordId(savedIssueRecord.getId()));
            serialRepository.saveAll(result.issuedSerials());
        }

        // Total remaining APPROVED stock across ALL batches for this part — low-stock
        // and the reported "on hand" quantity must reflect the whole part, not just
        // whichever single batch happened to be touched last.
        int totalRemainingApproved = balanceRepository.findAllBalancesByPart(id).stream()
                .filter(b -> b.getStatus() == StockStatus.APPROVED)
                .mapToInt(b -> b.getQuantity() != null ? b.getQuantity() : 0)
                .sum();

        try {
            inventoryProducer.sendMaterialIssuedEvent(
                MaterialIssuedEvent.builder()
                    .workOrderId(workOrderId)
                    .woNumber(woNumber)
                    .lineItemId(lineItemId)
                    .issueNumber(savedIssueRecord.getIssueNumber())
                    .partId(id)
                    .partName(part.getName())
                    .batchNumber(result.batchSummary())
                    .quantityIssued(totalQuantity)
                    .remainingQuantity(totalRemainingApproved)
                    .issuedTo(issuedTo)
                    .issuedBy(issuedBy)
                    .location(result.lastLocation() != null ? result.lastLocation() : "")
                    .serialNumbersSummary(result.serialNumbersSummary())
                    .heatLotSummary(result.heatLotSummary())
                    .build()
            );
        } catch (Exception ex) {
            log.warn("[KAFKA] MATERIAL_ISSUED publish failed for partId={}: {}", id, ex.getMessage());
        }

        checkAndPublishLowStock(part, totalRemainingApproved, result.batchSummary(), result.lastLocation());

        PartResponseDTO response = mapper.toDTO(part);
        response.setQuantity(totalRemainingApproved);
        response.setBatchNumber(result.batchSummary());
        response.setStatus(StockStatus.APPROVED.name());
        response.setMaterialIssueRecordId(savedIssueRecord.getId());
        response.setIssueNumber(savedIssueRecord.getIssueNumber());
        return response;
    }

    // ── PROCESS QA DECISION ──────────────────────────────────────────────────
    // Kafka: QA_STATUS_CHANGED → notification-service logs QA_APPROVED / QA_REJECTED

    @Override
    @Transactional
    @CacheEvict(value = "dashboardStats", allEntries = true)
    public PartResponseDTO processQADecision(Long id, String batch, Integer approvedQty, Integer rejectedQty,
                                              String criteria, String remarks, Set<String> actorRoles) {
        Part part = partRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Part not found"));

        // A PENDING_QA batch can be split across several bins (transferStock), so there may
        // be more than one row — the old single-row lookup threw IncorrectResultSize here.
        List<StockBalance> pendingRows = balanceRepository
                .findAllByPartIdAndBatchNumberAndStatusOrderByIdAsc(id, batch, StockStatus.PENDING_QA);
        if (pendingRows.isEmpty()) {
            throw new ResourceNotFoundException("Pending stock not found for batch: " + batch);
        }

        int approved = approvedQty != null ? approvedQty : 0;
        int rejected = rejectedQty != null ? rejectedQty : 0;
        if (approved < 0 || rejected < 0) {
            throw new IllegalArgumentException("Approved and rejected quantities cannot be negative.");
        }
        int pendingQty = pendingRows.stream().mapToInt(StockBalance::getQuantity).sum();
        if (approved + rejected != pendingQty) {
            throw new IllegalArgumentException("Approved (" + approved + ") + rejected (" + rejected
                    + ") must equal the pending quantity (" + pendingQty + ") for batch " + batch + ".");
        }

        StockBalance first = pendingRows.get(0);
        String loc = first.getLocation();
        LocalDateTime expiry = first.getExpiryDate();
        LocalDateTime manufacturedAt = first.getManufacturedAt();
        String poNumber = pendingRows.stream().map(StockBalance::getPoNumber)
                .filter(p -> p != null && !p.isBlank()).findFirst().orElse(null);

        String newStatus = rejected == 0 ? "APPROVED" : approved == 0 ? "REJECTED" : "PARTIALLY_APPROVED";

        if (approved > 0) {
            Set<String> requiredRoles = ruleEngine.getRequiredRoles("QA_RELEASE", Map.of("criticality", part.getCriticality()));
            if (!requiredRoles.isEmpty() && Collections.disjoint(requiredRoles, actorRoles)) {
                throw new IllegalArgumentException("Releasing a " + part.getCriticality()
                        + "-criticality part requires one of: " + requiredRoles + ".");
            }
        }

        // Distribute the approved / rejected split over the pending rows, keeping each
        // row's own location, manufacture date, expiry and PO number.
        int approvedLeft = approved;
        for (StockBalance row : pendingRows) {
            int rowQty = row.getQuantity();
            int a = Math.min(approvedLeft, rowQty);
            int r = rowQty - a;
            approvedLeft -= a;
            String rowPo = row.getPoNumber() != null && !row.getPoNumber().isBlank() ? row.getPoNumber() : poNumber;
            balanceRepository.delete(row);
            if (a > 0) {
                moveToStatus(id, batch, StockStatus.APPROVED, a, row.getLocation(),
                        row.getManufacturedAt(), row.getExpiryDate(), rowPo);
            }
            if (r > 0) {
                moveToStatus(id, batch, StockStatus.REJECTED, r, row.getLocation(),
                        row.getManufacturedAt(), row.getExpiryDate(), rowPo);
            }
        }

        if (part.isSerialRequired()) {
            List<StockSerial> pendingSerials = serialRepository
                    .findByPartIdAndBatchNumberAndStatusOrderByIdAsc(id, batch, SerialStatus.PENDING_QA);
            int idx = 0;
            for (StockSerial ss : pendingSerials) {
                ss.setStatus(idx < approved ? SerialStatus.APPROVED : SerialStatus.REJECTED);
                idx++;
            }
            serialRepository.saveAll(pendingSerials);
        }

        String ncrNumber = null;
        if (rejected > 0) {

            // GRN-FR / aerospace QC convention: a rejected batch doesn't just sit blocked —
            // it needs a Non-Conformance Report so it gets dispositioned (return to vendor,
            // scrap, or use-as-is under special approval) instead of staying REJECTED forever.
            ncrNumber = documentSequenceService.generate("NCR");
            ncrRepository.save(NonConformanceReport.builder()
                    .ncrNumber(ncrNumber)
                    .partId(id)
                    .partName(part.getName())
                    .batchNumber(batch)
                    .quantity(rejected)
                    .poNumber(poNumber)
                    .reason(remarks)
                    .status(NcrStatus.OPEN)
                    .build());
            log.info("[NCR] {} auto-created for rejected batch {} (partId={}, qty={})",
                    ncrNumber, batch, id, rejected);
        }

        transactionService.logTransaction(id, batch, "QA_DECISION", 0, null,
                "Moved to " + newStatus + " (approved=" + approved + ", rejected=" + rejected + "): "
                        + (criteria != null && !criteria.isBlank() ? "[" + criteria + "] " : "") + remarks);

        try {
            boolean expired = expiry != null && expiry.isBefore(LocalDateTime.now());
            inventoryProducer.sendQAStatusChangedEvent(
                QAStatusChangedEvent.builder()
                    .partId(id)
                    .partName(part.getName())
                    .batchNumber(batch)
                    .newStatus(newStatus)
                    .decision(newStatus)
                    .status(newStatus)           // legacy field
                    .inspectorName("QA Inspector")
                    .location(loc != null ? loc : "")
                    .remarks(remarks != null ? remarks : "")
                    .batchExpired(expired)
                    .expiryDate(expiry != null ? expiry.toString() : "")
                    .poNumber(poNumber)
                    .skuCode(part.getSkuCode())
                    .quantity(pendingQty)
                    .approvedQty(approved)
                    .rejectedQty(rejected)
                    .ncrNumber(ncrNumber)
                    .build()
            );
        } catch (Exception ex) {
            log.warn("[KAFKA] QA_STATUS_CHANGED publish failed for partId={}: {}", id, ex.getMessage());
        }

        // A rejection means less of this batch became available than was pending — the
        // part's total APPROVED stock can drop below reorder level here just as easily as
        // from a material issue, so the same check must run on this path too.
        checkAndPublishLowStock(part, totalApprovedStock(id), batch, loc);

        PartResponseDTO response = mapper.toDTO(part);
        response.setQuantity(approved);
        response.setBatchNumber(batch);
        response.setStatus(newStatus);
        response.setQaRemarks(remarks);
        response.setExpiryDate(expiry);
        response.setManufacturedAt(manufacturedAt);
        return response;
    }

    // Adds `qty` to the target status bucket for this part/batch, creating it if absent —
    // shared by both the approved and rejected sides of a (possibly partial) QA split.
    private void moveToStatus(Long partId, String batch, StockStatus status, int qty,
                              String location, LocalDateTime manufacturedAt, LocalDateTime expiry, String poNumber) {
        // Land the quantity on the existing bucket at the SAME location only. Adding onto any
        // other-location row and then overwriting its location silently moved stock between bins.
        List<StockBalance> existing = balanceRepository
                .findAllByPartIdAndBatchNumberAndStatusOrderByIdAsc(partId, batch, status);
        StockBalance target = existing.stream()
                .filter(b -> java.util.Objects.equals(b.getLocation(), location))
                .findFirst()
                .orElseGet(() -> StockBalance.builder()
                        .partId(partId).batchNumber(batch)
                        .status(status).quantity(0).location(location).build());
        target.setQuantity(target.getQuantity() + qty);
        if (target.getManufacturedAt() == null) target.setManufacturedAt(manufacturedAt);
        if (target.getExpiryDate() == null) target.setExpiryDate(expiry);
        if (poNumber != null && !poNumber.isBlank()) {
            target.setPoNumber(poNumber);
        }
        balanceRepository.save(target);
    }

    // Convenience overload — resolves the full pending quantity to one side, for callers
    // (the manual admin override endpoint) that only have a single status, not a split.
    @Override
    @Transactional
    @CacheEvict(value = "dashboardStats", allEntries = true)
    public PartResponseDTO processQADecision(Long id, String batch, String newStatus, String remarks, Set<String> actorRoles) {
        List<StockBalance> pendingRows = balanceRepository
                .findAllByPartIdAndBatchNumberAndStatusOrderByIdAsc(id, batch, StockStatus.PENDING_QA);
        if (pendingRows.isEmpty()) {
            throw new ResourceNotFoundException("Pending stock not found for batch: " + batch);
        }
        StockBalance pending = pendingRows.get(0);
        int qty = pendingRows.stream().mapToInt(StockBalance::getQuantity).sum();
        boolean approved = StockStatus.APPROVED.name().equalsIgnoreCase(newStatus);
        // AS9100: releasing stock needs operator + QA dual sign-off, which only the QA
        // Inspection flow (qa-service -> Kafka) enforces. This shortcut may only approve
        // customer returns (RMA); anything else can be rejected here but not approved.
        if (approved && (pending.getCustomerReturnRef() == null || pending.getCustomerReturnRef().isBlank())) {
            throw new IllegalArgumentException("Batch " + batch + " must be approved in QA Inspection "
                    + "(operator + QA dual sign-off). Only customer-return batches can be approved here.");
        }
        return processQADecision(id, batch, approved ? qty : 0, approved ? 0 : qty, null, remarks, actorRoles);
    }

    @Override
    @Transactional
    @CacheEvict(value = "dashboardStats", allEntries = true)
    public PartResponseDTO receiveCustomerReturn(Long id, int quantity, String location, String rmaRef) {
        if (rmaRef == null || rmaRef.isBlank()) {
            throw new IllegalArgumentException("RMA reference is required for a customer return.");
        }
        PartResponseDTO result = addStock(id, quantity, null, location, null, null,
                null, rmaRef.trim(), null, null, null, null, null, null);
        balanceRepository.findAllByPartIdAndBatchNumberAndStatusOrderByIdAsc(id, result.getBatchNumber(), StockStatus.PENDING_QA)
                .forEach(b -> {
                    b.setCustomerReturnRef(rmaRef.trim());
                    balanceRepository.save(b);
                });
        return result;
    }

    // ── REST QUERIES ─────────────────────────────────────────────────────────

    @Override
    public List<PartResponseDTO> getAllParts() {
        return partRepository.findAll().stream().map(p -> mapWithLiveStock(p, null)).toList();
    }

    @Override
    public Page<PartResponseDTO> getAllParts(Pageable pageable) {
        return partRepository.findAll(pageable).map(p -> mapWithLiveStock(p, null));
    }

    @Override
    public List<PartResponseDTO> searchByName(String name) {
        String q = name == null ? "" : name.trim();
        if (q.isEmpty()) return getAllParts();
        return partRepository.searchByText(q).stream()
                .map(p -> mapWithLiveStock(p, null)).toList();
    }

    @Override
    public List<InventoryTransaction> getTransactionHistory(Long partId) {
        return transactionService.getByPartId(partId);
    }

    @Override
    @Transactional
    @CacheEvict(value = "dashboardStats", allEntries = true)
    public void deletePart(Long id) {
        Part part = partRepository.findById(id)
                                .orElseThrow(() -> new ResourceNotFoundException("Part not found with ID: "+id));
        part.setStatus("INACTIVE");
        partRepository.save(part);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    // Serial effectivity "SN-001 -> SN-999": the range must not run backwards. Serials are compared
    // naturally (same prefix -> numeric suffix compared as a number, so SN-9 < SN-10).
    static void validateSerialEffectivity(String from, String to) {
        if (from == null || to == null || from.isBlank() || to.isBlank()) return;
        if (compareSerials(from.trim(), to.trim()) > 0) {
            throw new IllegalArgumentException("Serial effectivity range is reversed: 'From' (" + from.trim()
                    + ") must not come after 'To' (" + to.trim() + ").");
        }
    }

    static int compareSerials(String a, String b) {
        java.util.regex.Matcher ma = SERIAL.matcher(a), mb = SERIAL.matcher(b);
        if (ma.matches() && mb.matches() && ma.group(1).equalsIgnoreCase(mb.group(1))) {
            return new java.math.BigInteger(ma.group(2)).compareTo(new java.math.BigInteger(mb.group(2)));
        }
        return a.compareToIgnoreCase(b);
    }

    private static final java.util.regex.Pattern SERIAL = java.util.regex.Pattern.compile("^(.*?)(\\d+)$");

    @Override
    @Transactional
    @CacheEvict(value = "dashboardStats", allEntries = true)
    public PartResponseDTO updatePart(Long id, PartRequestDTO dto) {
        log.info("ERP: Updating material master for id: {}", id);
        Part part = partRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Not found"));

        // Validate against the EFFECTIVE state (existing values merged with incoming overrides),
        // since this is a partial update and either side of a rule may be omitted from the DTO.
        boolean effBatchRequired = dto.getBatchRequired() != null ? dto.getBatchRequired() : part.isBatchRequired();
        boolean effSerialRequired = dto.getSerialRequired() != null ? dto.getSerialRequired() : part.isSerialRequired();
        boolean effExpiryTracking = dto.getExpiryTracking() != null ? dto.getExpiryTracking() : part.isExpiryTracking();
        Integer effShelfLifeDays = dto.getShelfLifeDays() != null ? dto.getShelfLifeDays() : part.getShelfLifeDays();
        boolean effLifeLimited = dto.getLifeLimited() != null ? dto.getLifeLimited() : part.isLifeLimited();
        BigDecimal effLifeHours = dto.getLifeLimitHours() != null ? dto.getLifeLimitHours() : part.getLifeLimitHours();
        Integer effLifeCycles = dto.getLifeLimitCycles() != null ? dto.getLifeLimitCycles() : part.getLifeLimitCycles();
        Integer effLifeDays = dto.getLifeLimitDays() != null ? dto.getLifeLimitDays() : part.getLifeLimitDays();
        boolean effOutTimeTracked = dto.getOutTimeTracked() != null ? dto.getOutTimeTracked() : part.isOutTimeTracked();
        Integer effMaxOutMinutes = dto.getMaxOutTimeMinutes() != null ? dto.getMaxOutTimeMinutes() : part.getMaxOutTimeMinutes();
        Integer effMinStock = dto.getMinStock() != null ? dto.getMinStock() : part.getMinStock();
        Integer effReorderLevel = dto.getReorderLevel() != null ? dto.getReorderLevel() : part.getReorderLevel();
        Integer effMaxStock = dto.getMaxStock() != null ? dto.getMaxStock() : part.getMaxStock();
        validateItemMasterRules(effBatchRequired, effSerialRequired, effExpiryTracking,
                effShelfLifeDays, effLifeLimited, effLifeHours, effLifeCycles, effLifeDays,
                effOutTimeTracked, effMaxOutMinutes,
                effMinStock, effReorderLevel, effMaxStock);

        part.setName(dto.getName());
        part.setPartType(dto.getPartType());
        part.setCriticality(dto.getCriticality());
        part.setReorderLevel(dto.getReorderLevel());
        part.setSkuCode(dto.getSerialNumber());
        if (dto.getMinStock() != null) part.setMinStock(dto.getMinStock());
        if (dto.getMaxStock() != null) part.setMaxStock(dto.getMaxStock());
        if (dto.getSafetyStock() != null) part.setSafetyStock(dto.getSafetyStock());
        if (dto.getLeadTimeDays() != null) part.setLeadTimeDays(dto.getLeadTimeDays());
        if (dto.getShelfLifeDays() != null) part.setShelfLifeDays(dto.getShelfLifeDays());
        if (dto.getItemStatus() != null) part.setStatus(dto.getItemStatus());
        if (dto.getBatchRequired() != null) part.setBatchRequired(dto.getBatchRequired());
        if (dto.getSerialRequired() != null) part.setSerialRequired(dto.getSerialRequired());
        if (dto.getExpiryTracking() != null) part.setExpiryTracking(dto.getExpiryTracking());
        if (dto.getQcRequired() != null) part.setQcRequired(dto.getQcRequired());
        if (dto.getLifeLimited() != null) part.setLifeLimited(dto.getLifeLimited());
        if (dto.getLifeLimitHours() != null) part.setLifeLimitHours(dto.getLifeLimitHours());
        if (dto.getLifeLimitCycles() != null) part.setLifeLimitCycles(dto.getLifeLimitCycles());
        if (dto.getLifeLimitDays() != null) part.setLifeLimitDays(dto.getLifeLimitDays());
        if (dto.getOutTimeTracked() != null) part.setOutTimeTracked(dto.getOutTimeTracked());
        if (dto.getMaxOutTimeMinutes() != null) part.setMaxOutTimeMinutes(dto.getMaxOutTimeMinutes());
        if (dto.getStorageTempRange() != null) part.setStorageTempRange(blankToNull(dto.getStorageTempRange()));
        if (dto.getProcurementType() != null && !dto.getProcurementType().isBlank()) {
            part.setProcurementType(ProcurementType.parse(dto.getProcurementType()));
        }
        if (dto.getPreferredSupplierId() != null) part.setPreferredSupplierId(dto.getPreferredSupplierId());
        if (dto.getUnitPrice() != null) part.setUnitPrice(dto.getUnitPrice());
        if (dto.getTaxRatePercent() != null) part.setTaxRatePercent(dto.getTaxRatePercent());
        if (dto.getHsnCode() != null) part.setHsnCode(dto.getHsnCode());
        if (dto.getDescription() != null) part.setDescription(dto.getDescription());
        // AS9100 §8.1.2 configuration control: the revision only changes through an ECN/ECO cut-over,
        // which records approvals and opens the Delta FAI. Editing it here skipped both.
        if (dto.getRevision() != null && !dto.getRevision().isBlank()) {
            String requested = dto.getRevision().trim().toUpperCase();
            String current = part.getRevision() != null ? part.getRevision() : "A";
            if (!requested.equalsIgnoreCase(current)) {
                throw new IllegalArgumentException("Revision cannot be edited directly (current: " + current
                        + "). Raise an ECN/ECO to move this part to revision " + requested + ".");
            }
        }
        // Engineering fields: null = not sent (keep), blank = cleared by the user.
        if (dto.getDrawingNumber() != null) part.setDrawingNumber(blankToNull(dto.getDrawingNumber()));
        if (dto.getSpecification() != null) part.setSpecification(blankToNull(dto.getSpecification()));
        if (Boolean.TRUE.equals(dto.getClearEffectivityFromDate())) {
            part.setEffectivityFromDate(null);
        } else if (dto.getEffectivityFromDate() != null) {
            part.setEffectivityFromDate(dto.getEffectivityFromDate());
        }
        if (dto.getEffectivitySerialFrom() != null) part.setEffectivitySerialFrom(blankToNull(dto.getEffectivitySerialFrom()));
        if (dto.getEffectivitySerialTo() != null) part.setEffectivitySerialTo(blankToNull(dto.getEffectivitySerialTo()));
        if (dto.getExportControlRegime() != null && !dto.getExportControlRegime().isBlank()) {
            part.setExportControlRegime(dto.getExportControlRegime().trim().toUpperCase());
        }
        if (dto.getExportControlled() != null) {
            part.setExportControlled(dto.getExportControlled());
            if (!dto.getExportControlled() && dto.getExportControlRegime() == null) {
                part.setExportControlRegime("NONE");
                part.setMinimumClearanceLevel("STANDARD");
            }
        }
        if (dto.getEccnOrUsmlCode() != null) part.setEccnOrUsmlCode(blankToNull(dto.getEccnOrUsmlCode()));
        if (dto.getMinimumClearanceLevel() != null && !dto.getMinimumClearanceLevel().isBlank()) {
            part.setMinimumClearanceLevel(dto.getMinimumClearanceLevel().trim().toUpperCase());
        }
        normalizeAndValidateExportControl(part);
        validateSerialEffectivity(part.getEffectivitySerialFrom(), part.getEffectivitySerialTo());

        Part saved = partRepository.save(part);
        checkAndPublishLowStock(saved, totalApprovedStock(saved.getId()), null, null);
        return mapWithLiveStock(saved, null);
    }

    private static void normalizeAndValidateExportControl(Part part) {
        String regime = part.getExportControlRegime() == null || part.getExportControlRegime().isBlank()
                ? "NONE" : part.getExportControlRegime().trim().toUpperCase();
        if (!java.util.Set.of("NONE", "EAR", "ITAR").contains(regime)) {
            throw new IllegalArgumentException("Invalid exportControlRegime '" + regime + "'. Allowed: NONE, EAR, ITAR.");
        }
        String clearance = part.getMinimumClearanceLevel() == null || part.getMinimumClearanceLevel().isBlank()
                ? "STANDARD" : part.getMinimumClearanceLevel().trim().toUpperCase();
        if (!java.util.Set.of("STANDARD", "EXPORT_CONTROLLED", "ITAR_RESTRICTED").contains(clearance)) {
            throw new IllegalArgumentException(
                    "Invalid minimumClearanceLevel '" + clearance + "'. Allowed: STANDARD, EXPORT_CONTROLLED, ITAR_RESTRICTED.");
        }
        if ("ITAR".equals(regime)) {
            part.setExportControlled(true);
            clearance = "ITAR_RESTRICTED";
        } else if ("EAR".equals(regime)) {
            part.setExportControlled(true);
            if ("STANDARD".equals(clearance)) clearance = "EXPORT_CONTROLLED";
        } else if (part.isExportControlled() && "STANDARD".equals(clearance)) {
            clearance = "EXPORT_CONTROLLED";
        } else if ("ITAR_RESTRICTED".equals(clearance) || "EXPORT_CONTROLLED".equals(clearance)) {
            part.setExportControlled(true);
        }
        part.setExportControlRegime(regime);
        part.setMinimumClearanceLevel(clearance);
        if (part.getEccnOrUsmlCode() != null && part.getEccnOrUsmlCode().isBlank()) {
            part.setEccnOrUsmlCode(null);
        }
    }

    @Override
    @Transactional
    @CacheEvict(value = "dashboardStats", allEntries = true)
    public void reserveStock(Long partId, String batch, int quantity) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("Reserve quantity must be greater than zero.");
        }
        Part part = partRepository.findById(partId)
                .orElseThrow(() -> new ResourceNotFoundException("Part not found"));
        // Same multi-location caveat as issueToProductionWithAllocation — a batch's APPROVED
        // stock can be spread across more than one StockBalance row (bin-to-bin transfer), so
        // resolve against all of them rather than a single-result lookup that throws once a
        // second row exists.
        List<StockBalance> approvedBalances = balanceRepository
                .findAllByPartIdAndBatchNumberAndStatusOrderByIdAsc(partId, batch, StockStatus.APPROVED);
        for (StockBalance ab : approvedBalances) {
            if (ab.getQuantity() != null && ab.getQuantity() > 0) {
                assertNotExpired(ab);
            }
        }
        int totalApproved = approvedBalances.stream()
                .mapToInt(b -> b.getQuantity() != null ? b.getQuantity() : 0).sum();
        if (approvedBalances.isEmpty()) {
            throw new IllegalStateException("Approved stock not found");
        }
        if (totalApproved < quantity)
            throw new IllegalStateException("Insufficient stock to reserve");
        if (part.isSerialRequired() && part.isLifeLimited()) {
            long validCount = serialRepository.findByPartIdAndBatchNumberAndStatusOrderByIdAsc(partId, batch, SerialStatus.APPROVED)
                    .stream()
                    .filter(s -> !LlpPolicyHelper.isLifeExpired(part, s))
                    .count();
            if (validCount < quantity) {
                throw new IllegalStateException("LLP Hard Stop: Batch " + batch + " has only " + validCount
                        + " non-life-expired serial(s) available (requested " + quantity + ").");
            }
        }
        // Out-Time Hard Stop applies to every out-time-tracked part, not only LLPs.
        outTimeService.assertWithinOutTime(part, batch);

        int remaining = quantity;
        for (StockBalance unlocked : approvedBalances) {
            if (remaining <= 0) break;
            // Lock immediately before mutating and re-validate against the freshly-locked
            // quantity — the pre-check above (totalApproved < quantity) used an unlocked
            // read that a concurrent reservation/issue could have already invalidated.
            StockBalance b = balanceRepository.lockById(unlocked.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Stock balance not found: " + unlocked.getId()));
            int have = b.getQuantity() != null ? b.getQuantity() : 0;
            if (have <= 0) continue;
            int take = Math.min(remaining, have);
            b.setQuantity(have - take);
            balanceRepository.save(b);
            remaining -= take;
        }
        if (remaining > 0) {
            throw new IllegalStateException("Insufficient stock to reserve — concurrent update reduced "
                    + "available quantity for batch " + batch);
        }

        List<StockBalance> reservedBalances = balanceRepository
                .findAllByPartIdAndBatchNumberAndStatusOrderByIdAsc(partId, batch, StockStatus.RESERVED);
        StockBalance reservedStock;
        if (!reservedBalances.isEmpty()) {
            reservedStock = balanceRepository.lockById(reservedBalances.get(0).getId())
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "Stock balance not found: " + reservedBalances.get(0).getId()));
        } else {
            reservedStock = StockBalance.builder()
                    .partId(partId).batchNumber(batch)
                    .status(StockStatus.RESERVED).quantity(0).build();
        }

        reservedStock.setExpiryDate(approvedBalances.get(0).getExpiryDate());
        reservedStock.setManufacturedAt(approvedBalances.get(0).getManufacturedAt());
        reservedStock.setQuantity(reservedStock.getQuantity() + quantity);
        balanceRepository.save(reservedStock);

        // Net quantity for this batch is unchanged — it's moving between buckets
        // (APPROVED -> RESERVED), not entering or leaving stock. Log 0, same as
        // QA_DECISION, so the ledger's running balance stays accurate.
        transactionService.logTransaction(partId, batch, "STOCK_RESERVATION",
                0, null, "Reserved for Work Order (" + quantity + " units)");

        // Reserving takes stock out of the AVAILABLE (APPROVED) bucket just as materially as
        // issuing it does — total APPROVED can cross the reorder threshold here too.
        checkAndPublishLowStock(part, totalApprovedStock(partId), batch,
                approvedBalances.get(0).getLocation());
    }

    @Override
    @Transactional
    @CacheEvict(value = "dashboardStats", allEntries = true)
    public void releaseReservation(Long partId, String batch, int quantity){
        if(quantity <= 0) {
            throw new IllegalArgumentException("Release quantity must be greater than zero");
        }
        // Same multi-location caveat as reserveStock/issueToProductionWithAllocation.
        List<StockBalance> reservedBalances = balanceRepository
                .findAllByPartIdAndBatchNumberAndStatusOrderByIdAsc(partId, batch, StockStatus.RESERVED);
        int totalReserved = reservedBalances.stream()
                .mapToInt(b -> b.getQuantity() != null ? b.getQuantity() : 0).sum();
        if (reservedBalances.isEmpty()) {
            throw new IllegalStateException("Reserved stock not found for batch:" + batch);
        }
        if(totalReserved < quantity) {
            throw new IllegalStateException("Cannot release " + quantity + " units - only" +  totalReserved + " cirrently RESERVED for batch " + batch);
        }

        int remaining = quantity;
        for (StockBalance unlocked : reservedBalances) {
            if (remaining <= 0) break;
            // Lock immediately before mutating and re-validate against the freshly-locked
            // quantity — closes the same race as reserveStock/deductAndBuildLines.
            StockBalance b = balanceRepository.lockById(unlocked.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Stock balance not found: " + unlocked.getId()));
            int have = b.getQuantity() != null ? b.getQuantity() : 0;
            if (have <= 0) continue;
            int take = Math.min(remaining, have);
            b.setQuantity(have - take);
            balanceRepository.save(b);
            remaining -= take;
            // Return the units to APPROVED at the SAME bin, carrying the lot's
            // manufacture date, expiry and PO number (previously all were dropped and
            // the released stock landed on a row with no location).
            moveToStatus(partId, batch, StockStatus.APPROVED, take, b.getLocation(),
                    b.getManufacturedAt(), b.getExpiryDate(), b.getPoNumber());
        }
        if (remaining > 0) {
            throw new IllegalStateException("Cannot release " + quantity + " units - concurrent update reduced "
                    + "RESERVED quantity for batch " + batch);
        }

        //netquantity unchanges - moving RESERVED -> APPROVED, same zero-log convention
        transactionService.logTransaction(partId, batch, "STOCK_RESERVATION_RELEASE", 0, null,
                "Released reservation back to available stock (" + quantity + " units)");
    }

    @Override
    @Transactional
    @CacheEvict(value = "dashboardStats", allEntries = true)
    public void consumeReservedStock(Long partId, String batch, int quantity) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("Consume quantity must be greater than zero.");
        }
        // Same multi-location caveat as reserveStock/releaseReservation.
        List<StockBalance> reservedBalances = balanceRepository
                .findAllByPartIdAndBatchNumberAndStatusOrderByIdAsc(partId, batch, StockStatus.RESERVED);
        int totalReserved = reservedBalances.stream()
                .mapToInt(b -> b.getQuantity() != null ? b.getQuantity() : 0).sum();
        if (reservedBalances.isEmpty()) {
            throw new IllegalStateException("Reserved stock not found for batch: " + batch);
        }
        if (totalReserved < quantity) {
            throw new IllegalStateException("Cannot ship " + quantity + " units - only " + totalReserved
                    + " currently RESERVED for batch " + batch);
        }

        int remaining = quantity;
        for (StockBalance unlocked : reservedBalances) {
            if (remaining <= 0) break;
            // Lock immediately before mutating and re-validate against the freshly-locked
            // quantity — closes the same race as reserveStock/releaseReservation.
            StockBalance b = balanceRepository.lockById(unlocked.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Stock balance not found: " + unlocked.getId()));
            int have = b.getQuantity() != null ? b.getQuantity() : 0;
            if (have <= 0) continue;
            int take = Math.min(remaining, have);
            b.setQuantity(have - take);
            balanceRepository.save(b);
            remaining -= take;
        }
        if (remaining > 0) {
            throw new IllegalStateException("Cannot ship " + quantity + " units - concurrent update reduced "
                    + "RESERVED quantity for batch " + batch);
        }

        // Unlike reserve/release, this is a real decrease — the stock physically left the
        // building — so the log entry carries the actual negative delta, same convention
        // as PRODUCTION_ISSUE.
        transactionService.logTransaction(partId, batch, "SALES_DISPATCH", -quantity, null,
                "Shipped against a Sales Order dispatch (" + quantity + " units)");
    }

    @Override
    @Transactional
    public PartResponseDTO addStockWithConversion(Long id, int inputQty, String inputUom,
                                                   String batch, String loc) {
        Part part = partRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Part not found"));

        double factor = 1.0;
        if (!part.getUom().equals(inputUom)) {
            UomConversion conv = uomRepository.findByFromUomAndToUom(inputUom, part.getUom())
                    .orElseThrow(() -> new RuntimeException("No UOM conversion found: "
                            + inputUom + " -> " + part.getUom()));
            factor = conv.getFactor();
        }

        return addStock(id, (int) (inputQty * factor), batch, loc, null, null,
                null, null, null, null, null, null, null, null);
    }

    @Override
    @Transactional
    public void transferStock(Long id, String batch, String fromBin, String toBin, int qty) {
        if(qty <= 0) throw new IllegalArgumentException("Transfer quantity must be greater than zero");
        if(fromBin != null && fromBin.equals(toBin)) {
            throw new IllegalArgumentException("Source and target bin locations must be different");
        }
        locationService.assertActive(toBin);

        StockBalance sourceUnlocked = balanceRepository
                .findByPartIdAndBatchNumberAndLocation(id, batch, fromBin)
                .orElseThrow(() -> new RuntimeException("Source bin location not found"));

        // Lock immediately before mutating and re-validate against the freshly-locked
        // quantity — closes the same race as the other StockBalance mutators.
        StockBalance source = balanceRepository.lockById(sourceUnlocked.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Stock balance not found: " + sourceUnlocked.getId()));

        if (source.getQuantity() < qty) throw new IllegalStateException("Not enough stock in source bin");

        source.setQuantity(source.getQuantity() - qty);
        if(source.getQuantity() == 0) {
            balanceRepository.delete(source);
        } else {
            balanceRepository.save(source);
        }

        // Match the target row on status too: otherwise moving APPROVED units into a bin that
        // already holds a RESERVED / PENDING_QA row of the same batch merged them into it.
        StockBalance targetUnlocked = balanceRepository
                .findByPartIdAndBatchNumberAndLocationAndStatus(id, batch, toBin, source.getStatus())
                .orElse(null);
        StockBalance target;
        if (targetUnlocked != null) {
            target = balanceRepository.lockById(targetUnlocked.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Stock balance not found: " + targetUnlocked.getId()));
        } else {
            target = StockBalance.builder()
                    .partId(id).batchNumber(batch)
                    .location(toBin).status(source.getStatus()).quantity(0).build();
        }

        target.setQuantity(target.getQuantity() + qty);
        // Carry ALL lot metadata to the new bin — manufacturedAt (shelf-life/cure date),
        // PO number (supplier traceability / RTV debit note) and customer-return ref were lost.
        target.setExpiryDate(source.getExpiryDate());
        if (target.getManufacturedAt() == null) target.setManufacturedAt(source.getManufacturedAt());
        if (target.getPoNumber() == null) target.setPoNumber(source.getPoNumber());
        if (target.getCustomerReturnRef() == null) target.setCustomerReturnRef(source.getCustomerReturnRef());
        if (target.getSourceProductionOrderRef() == null) target.setSourceProductionOrderRef(source.getSourceProductionOrderRef());
        balanceRepository.save(target);

        if (source.getStatus() != null) {
            SerialStatus serialStatus = SerialStatus.valueOf(source.getStatus().name());
            List<StockSerial> binSerials = serialRepository
                    .findByPartIdAndBatchNumberAndLocationAndStatusOrderByIdAsc(id, batch, fromBin, serialStatus);
            if (!binSerials.isEmpty()) {
                List<StockSerial> moved = binSerials.subList(0, Math.min(qty, binSerials.size()));
                moved.forEach(s -> s.setLocation(toBin));
                serialRepository.saveAll(moved);
            }
        }

        // Net quantity for this batch is unchanged — same bin-to-bin caveat as
        // STOCK_RESERVATION above. Log 0 so the ledger's running balance stays accurate.
        transactionService.logTransaction(id, batch, "LOCATION_TRANSFER",
                0, null, "Moved " + qty + " units from " + fromBin + " to " + toBin);
    }

    // ── Private Helpers ──────────────────────────────────────────────────────

    // Total APPROVED (available) stock across every batch/location for this part —
    // the number reorder-level comparisons must use, not any single batch/location row.
    private int totalApprovedStock(Long partId) {
        return balanceRepository.findAllBalancesByPart(partId).stream()
                .filter(b -> b.getStatus() == StockStatus.APPROVED)
                .mapToInt(b -> b.getQuantity() != null ? b.getQuantity() : 0)
                .sum();
    }

    // Centralized low-stock check — must be called after ANY change that can reduce a
    // part's total APPROVED quantity (material issue, QA rejection, reservation), not just
    // the original "issue material to a Work Order" path. Missing this on a path means a
    // part can silently drop below reorder level with no auto-PR ever raised for it.
    private void checkAndPublishLowStock(Part part, int totalRemainingApproved, String batchNumber, String location) {
        if (part.getReorderLevel() != null && totalRemainingApproved <= part.getReorderLevel()) {
            try {
                inventoryProducer.sendLowStockEvent(
                    StockLowEvent.builder()
                        .partId(part.getId())
                        .partName(part.getName())
                        .skuCode(part.getSkuCode())
                        .batchNumber(batchNumber != null ? batchNumber : "")
                        .currentQuantity(totalRemainingApproved)
                        .reorderLevel(part.getReorderLevel())
                        .location(location != null ? location : "")
                        .procurementType(part.getProcurementType() != null
                                ? part.getProcurementType().name() : ProcurementType.BUY.name())
                        .build()
                );
            } catch (Exception ex) {
                log.warn("[KAFKA] STOCK_LOW publish failed for partId={}: {}", part.getId(), ex.getMessage());
            }
        }
    }

    /** Builds a structured GRN remark string for transaction traceability (F-36 GRN Form) */
    private String buildGrnRemark(String grnNumber, String challanNumber,
                                   String supplierName, String transportName,
                                   int receivedQty, Integer inspectionQty, StockStatus targetStatus) {
        StringBuilder sb = new StringBuilder("Inward to ").append(targetStatus.name());
        if (grnNumber    != null && !grnNumber.isBlank())    sb.append(" | GRN:").append(grnNumber.trim());
        if (challanNumber!= null && !challanNumber.isBlank()) sb.append(" | Challan:").append(challanNumber.trim());
        if (supplierName != null && !supplierName.isBlank())  sb.append(" | Supplier:").append(supplierName.trim());
        if (transportName!= null && !transportName.isBlank()) sb.append(" | Transport:").append(transportName.trim());
        sb.append(" | Recd Qty:").append(receivedQty);
        if (inspectionQty != null)                           sb.append(" | Insp Qty:").append(inspectionQty);
        return sb.toString();
    }

    /**
     * ITM-BR-002: batch and serial tracking are mutually exclusive.
     * ITM-BR-003: expiry tracking requires a shelf life.
     * ITM-BR-006: minStock <= reorderLevel <= maxStock when all three are set.
     */

    private void validateItemMasterRules(boolean batchRequired, boolean serialRequired,
                                          boolean expiryTracking, Integer shelfLifeDays,
                                          boolean lifeLimited, BigDecimal lifeLimitHours,
                                          Integer lifeLimitCycles, Integer lifeLimitDays,
                                          boolean outTimeTracked, Integer maxOutTimeMinutes,
                                          Integer minStock, Integer reorderLevel, Integer maxStock) {
        if (batchRequired && serialRequired) {
            throw new IllegalArgumentException(
                    "ITM-BR-002: Batch and Serial tracking are mutually exclusive.");
        }
        if (expiryTracking && shelfLifeDays == null) {
            throw new IllegalArgumentException(
                    "ITM-BR-003: Expiry tracking requires a shelf life (days) to be set.");
        }
        if (lifeLimited) {
            if (!serialRequired) {
                throw new IllegalArgumentException(
                        "ITM-BR-007: Life-Limited Parts must have Serial Required enabled.");
            }
            boolean hasLimit = (lifeLimitHours != null && lifeLimitHours.compareTo(BigDecimal.ZERO) > 0)
                    || (lifeLimitCycles != null && lifeLimitCycles > 0)
                    || (lifeLimitDays != null && lifeLimitDays > 0);
            if (!hasLimit) {
                throw new IllegalArgumentException(
                        "ITM-BR-007: Life-Limited Parts require at least one limit (Hours, Cycles, or Days > 0).");
            }
        }
        if (outTimeTracked && (maxOutTimeMinutes == null || maxOutTimeMinutes <= 0)) {
            throw new IllegalArgumentException(
                    "ITM-BR-008: Out-Time tracking requires Max Out-Time (minutes) > 0.");
        }
        if (minStock != null && reorderLevel != null && minStock > reorderLevel) {
            throw new IllegalArgumentException(
                    "ITM-BR-006: Invalid limits — Min Stock must be <= Reorder Level.");
        }
        if (reorderLevel != null && maxStock != null && reorderLevel > maxStock) {
            throw new IllegalArgumentException(
                    "ITM-BR-006: Invalid limits — Reorder Level must be <= Max Stock.");
        }
    }

    private PartResponseDTO mapWithLiveStock(Part part, StockStatus status) {
        PartResponseDTO dto = mapper.toDTO(part);

        List<StockBalance> balances = balanceRepository.findAllBalancesByPart(part.getId());
        Map<String, BatchOutTimeDTO> outTimeByBatch = outTimeService.getSnapshotMapForPart(part);

        dto.setBalances(balances.stream()
                .map(b -> {
                    BatchOutTimeDTO ot = outTimeByBatch.get(b.getBatchNumber());
                    return StockBalanceDTO.builder()
                            .batchNumber(b.getBatchNumber())
                            .status(b.getStatus().name())
                            .quantity(b.getQuantity())
                            .location(b.getLocation())
                            .expiryDate(b.getExpiryDate())
                            .manufacturedAt(b.getManufacturedAt())
                            .poNumber(b.getPoNumber())
                            .outTimeState(ot != null ? ot.getOutTimeState() : null)
                            .totalOutMinutes(ot != null ? ot.getTotalOutMinutes() : null)
                            .effectiveLimitMinutes(ot != null ? ot.getEffectiveLimitMinutes() : null)
                            .remainingOutMinutes(ot != null ? ot.getRemainingOutMinutes() : null)
                            .outTimeExpired(ot != null && ot.isOutTimeExpired())
                            .build();
                })
                .toList());

        // Surfaced separately from the APPROVED-only summary above so callers (e.g.
        // the Work Order Stock Check widget) can tell "arrived but awaiting QA"
        // apart from "not arrived at all" instead of both looking like a shortage.
        long pendingQaQty = balances.stream()
                .filter(b -> b.getStatus() == StockStatus.PENDING_QA)
                .mapToLong(b -> b.getQuantity() != null ? b.getQuantity() : 0L)
                .sum();
        dto.setPendingQaQuantity((int) pendingQaQty);

        if (status != null) {
            // Caller asked for a specific bucket (e.g. getById(..., APPROVED)) — keep
            // that exact, pre-existing behavior.
            long qty = balances.stream()
                    .filter(b -> b.getStatus() == status)
                    .mapToLong(b -> b.getQuantity() != null ? b.getQuantity() : 0L)
                    .sum();
            dto.setQuantity((int) qty);
            balances.stream()
                    .filter(b -> b.getStatus() == status)
                    .findFirst()
                    .ifPresentOrElse(b -> {
                        dto.setBatchNumber(b.getBatchNumber());
                        dto.setStatus(b.getStatus().name());
                        dto.setLocation(b.getLocation());
                        dto.setExpiryDate(b.getExpiryDate());
                        dto.setManufacturedAt(b.getManufacturedAt());
                    }, () -> dto.setStatus("EMPTY"));
            return dto;
        }

        // General list/search/get: the top-level fields summarize USABLE (APPROVED)
        // stock only — pending/rejected/reserved batches must never be counted as
        // available or silently mask each other out here.
        long approvedQty = balances.stream()
                .filter(b -> b.getStatus() == StockStatus.APPROVED)
                .mapToLong(b -> b.getQuantity() != null ? b.getQuantity() : 0L)
                .sum();
        dto.setQuantity((int) approvedQty);

        StockBalance approvedBalance = balances.stream()
                .filter(b -> b.getStatus() == StockStatus.APPROVED)
                .findFirst()
                .orElse(null);

        if (approvedBalance != null) {
            dto.setBatchNumber(approvedBalance.getBatchNumber());
            dto.setStatus(StockStatus.APPROVED.name());
            dto.setLocation(approvedBalance.getLocation());
            dto.setExpiryDate(approvedBalance.getExpiryDate());
            dto.setManufacturedAt(approvedBalance.getManufacturedAt());
        } else if (!balances.isEmpty()) {
            // No usable stock, but something exists (pending/reserved/rejected) —
            // surface the most attention-worthy one instead of claiming EMPTY.
            StockBalance attentionBalance = balances.stream()
                    .min(java.util.Comparator.comparingInt(b -> switch (b.getStatus()) {
                        case PENDING_QA -> 0;
                        case REJECTED   -> 1;
                        case RESERVED   -> 2;
                        case APPROVED   -> 3; // unreachable here, kept for exhaustiveness
                    }))
                    .orElse(balances.get(0));
            dto.setBatchNumber(attentionBalance.getBatchNumber());
            dto.setStatus(attentionBalance.getStatus().name());
            dto.setLocation(attentionBalance.getLocation());
            dto.setExpiryDate(attentionBalance.getExpiryDate());
            dto.setManufacturedAt(attentionBalance.getManufacturedAt());
        } else {
            dto.setStatus("EMPTY");
        }

        return dto;
    }

    @Override
    @Transactional
    @CacheEvict(value = "dashboardStats", allEntries = true)
    public ImportResultDTO importParts(List<PartImportRowDTO> rows) {
        List<ImportRowError> errors = new java.util.ArrayList<>();
        int success = 0;

        for (int i = 0; i < rows.size(); i++) {
            PartImportRowDTO row = rows.get(i);
            int rowNumber = i + 1;
            try {
                if (row.getName() == null || row.getName().isBlank()) {
                    throw new IllegalArgumentException("Name is required");
                }
                if (row.getSkuCode() == null || row.getSkuCode().isBlank()) {
                    throw new IllegalArgumentException("SKU Code is required");
                }
                if (partRepository.findBySkuCode(row.getSkuCode()).isPresent()) {
                    throw new IllegalArgumentException("SKU already exists: " + row.getSkuCode());
                }

                Part part = Part.builder()
                        .name(row.getName())
                        .skuCode(row.getSkuCode())
                        .partType(row.getPartType())
                        .uom(row.getUom())
                        .reorderLevel(row.getReorderLevel())
                        .criticality(row.getCriticality())
                        .build();
                partRepository.save(part);
                success++;
            } catch (Exception e) {
                errors.add(new ImportRowError(rowNumber, row.getSkuCode(), e.getMessage()));
            }
        }

        return ImportResultDTO.builder()
                .successCount(success)
                .failureCount(errors.size())
                .errors(errors)
                .build();
    }

    private boolean isExpired(StockBalance b) {
        return b.getExpiryDate() != null && !b.getExpiryDate().isAfter(LocalDateTime.now());
    }

    private void assertNotExpired(StockBalance b) {
        if (isExpired(b)) {
            throw new IllegalStateException("Shelf-life expired: batch " + b.getBatchNumber()
                    + " expired on " + b.getExpiryDate().toLocalDate()
                    + " and cannot be issued or reserved.");
        }
    }

    private List<String> createSerialsForReceipt(Part part, int quantity, String batch, String grnNumber,
                                                 String loc, String poNumber, LocalDateTime manufacturedAt,
                                                 LocalDateTime expiryDate, SerialStatus serialStatus,
                                                 String heatLotNumber, List<String> requestedSerials) {
        List<String> cleaned = new java.util.ArrayList<>();
        if (requestedSerials != null) {
            for (String s : requestedSerials) {
                if (s != null && !s.isBlank()) cleaned.add(s.trim());
            }
        }
        if (!cleaned.isEmpty() && cleaned.size() != quantity) {
            throw new IllegalArgumentException(
                    "Serial-tracked part '" + part.getSkuCode() + "' requires exactly " + quantity
                    + " unique serial number(s), but received " + cleaned.size() + ".");
        }
        if (cleaned.isEmpty()) {
            for (int i = 0; i < quantity; i++) {
                cleaned.add(documentSequenceService.generate("SN"));
            }
        }

        Set<String> seen = new java.util.HashSet<>();
        List<StockSerial> toSave = new java.util.ArrayList<>();
        String normalizedHeat = heatLotNumber != null && !heatLotNumber.isBlank() ? heatLotNumber.trim() : null;
        String normalizedPo = poNumber != null && !poNumber.isBlank() ? poNumber : null;
        for (String sn : cleaned) {
            if (!seen.add(sn.toUpperCase())) {
                throw new IllegalArgumentException("Duplicate serial number in receipt: " + sn);
            }
            if (serialRepository.existsByPartIdAndSerialNumberIgnoreCase(part.getId(), sn)) {
                throw new IllegalArgumentException(
                        "Serial number '" + sn + "' already exists for part " + part.getSkuCode() + ".");
            }
            toSave.add(StockSerial.builder()
                    .partId(part.getId())
                    .serialNumber(sn)
                    .batchNumber(batch)
                    .heatLotNumber(normalizedHeat)
                    .status(serialStatus)
                    .location(loc)
                    .poNumber(normalizedPo)
                    .grnNumber(grnNumber)
                    .manufacturedAt(manufacturedAt)
                    .expiryDate(expiryDate)
                    .build());
        }
        for (StockSerial s : toSave) {
            LlpPolicyHelper.assertLlpNotExpired(part, s);
        }
        List<StockSerial> savedSerials = serialRepository.saveAll(toSave);
        if (part.isLifeLimited()) {
            List<LlpUsageLog> birthLogs = savedSerials.stream()
                    .map(s -> LlpUsageLog.builder()
                            .stockSerialId(s.getId())
                            .partId(part.getId())
                            .serialNumber(s.getSerialNumber())
                            .eventType(LlpEventType.BIRTH)
                            .hoursDelta(BigDecimal.ZERO)
                            .cyclesDelta(0)
                            .tsnAfter(BigDecimal.ZERO)
                            .csnAfter(0)
                            .tsoAfter(BigDecimal.ZERO)
                            .csoAfter(0)
                            .referenceDoc(grnNumber + (normalizedPo != null ? " / " + normalizedPo : ""))
                            .remarks("Received into stock (Back-to-birth record created)")
                            .recordedBy("system")
                            .build())
                    .toList();
            llpUsageLogRepository.saveAll(birthLogs);
        }
        return cleaned;
    }
}