package com.aerospace.inventory_service.service.impl;

import com.aerospace.inventory_service.dto.FormGrnRequest;
import com.aerospace.inventory_service.dto.MaterialReceiptRequest;
import com.aerospace.inventory_service.dto.MaterialReceiptResponse;
import com.aerospace.inventory_service.dto.PartResponseDTO;
import com.aerospace.inventory_service.entity.MaterialReceipt;
import com.aerospace.inventory_service.entity.MaterialReceiptItem;
import com.aerospace.inventory_service.entity.MaterialReceiptStatus;
import com.aerospace.inventory_service.entity.Part;
import com.aerospace.inventory_service.event.MaterialReceivedEvent;
import com.aerospace.inventory_service.event.producer.InventoryProducer;
import com.aerospace.inventory_service.exception.ResourceNotFoundException;
import com.aerospace.inventory_service.mapper.MaterialReceiptMapper;
import com.aerospace.inventory_service.repository.MaterialReceiptRepository;
import com.aerospace.inventory_service.repository.PartRepository;
import com.aerospace.common.numbering.DocumentSequenceService;
import com.aerospace.inventory_service.service.MaterialReceiptService;
import com.aerospace.inventory_service.service.PartService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class MaterialReceiptServiceImpl implements MaterialReceiptService {

    private final MaterialReceiptRepository receiptRepository;
    private final PartRepository partRepository;
    private final PartService partService;
    private final DocumentSequenceService documentSequenceService;
    private final MaterialReceiptMapper mapper;
    private final InventoryProducer inventoryProducer;

    @Override
    @Transactional
    public MaterialReceiptResponse createReceipt(MaterialReceiptRequest request) {
        String mrNumber = documentSequenceService.generate("MR");

        MaterialReceipt receipt = MaterialReceipt.builder()
                .mrNumber(mrNumber)
                .poNumber(request.getPoNumber())
                .supplierName(request.getSupplierName())
                .challanNumber(request.getChallanNumber())
                .transportName(request.getTransportName())
                .receivedBy(request.getReceivedBy())
                .status(MaterialReceiptStatus.RECEIVED_AT_GATE)
                .build();

        List<MaterialReceiptItem> items = new ArrayList<>();
        if (request.getItems() != null) {
            request.getItems().forEach(i -> items.add(MaterialReceiptItem.builder()
                    .materialReceipt(receipt)
                    .skuCode(i.getSkuCode())
                    .quantity(i.getQuantity())
                    .uom(i.getUom())
                    .build()));
        }
        receipt.setItems(items);

        MaterialReceipt saved = receiptRepository.save(receipt);
        log.info("[MATERIAL-RECEIPT] {} recorded at gate for PO {}", mrNumber, request.getPoNumber());
        return mapper.toDTO(saved);
    }

    @Override
    public List<MaterialReceiptResponse> getAll(String status) {
        List<MaterialReceipt> receipts = (status != null && !status.isBlank())
                ? receiptRepository.findByStatus(MaterialReceiptStatus.valueOf(status.toUpperCase()))
                : receiptRepository.findAll();
        return receipts.stream().map(mapper::toDTO).toList();
    }

    @Override
    public MaterialReceiptResponse getById(Long id) {
        return mapper.toDTO(findOrThrow(id));
    }

    // GRN is only ever formed from a MaterialReceipt that hasn't been processed yet —
    // this is what enforces "gate receipt before GRN" at the API level, not just the UI.
    @Override
    @Transactional
    public MaterialReceiptResponse formGrn(Long id, FormGrnRequest request) {
        MaterialReceipt receipt = findOrThrow(id);
        if (receipt.getStatus() == MaterialReceiptStatus.GRN_FORMED) {
            throw new IllegalStateException("GRN has already been formed from Material Receipt " + receipt.getMrNumber() + ".");
        }

        // Validate EVERY line before receiving any of them. addStock publishes Kafka events
        // per line, and those can't be rolled back — so a failure on line 3 must not happen
        // after lines 1-2 have already announced stock that the DB rollback then removes.
        java.util.Map<MaterialReceiptItem, Part> parts = new java.util.IdentityHashMap<>();
        java.util.List<String> problems = new java.util.ArrayList<>();
        for (MaterialReceiptItem item : receipt.getItems()) {
            Part part = partRepository.findBySkuCode(item.getSkuCode())
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "SKU " + item.getSkuCode() + " on receipt " + receipt.getMrNumber()
                                    + " does not match any inventory item."));
            parts.put(item, part);
            if (part.isExpiryTracking()) {
                java.time.LocalDateTime expiry = request.getExpiryDate();
                if (expiry == null && request.getManufacturedAt() != null && part.getShelfLifeDays() != null) {
                    expiry = request.getManufacturedAt().plusDays(part.getShelfLifeDays());
                }
                if (expiry == null) {
                    problems.add(item.getSkuCode() + " is expiry-tracked — enter the Manufactured / Cure Date"
                            + (part.getShelfLifeDays() != null ? " (shelf life " + part.getShelfLifeDays() + " days)" : "")
                            + " or the Batch Expiry Date.");
                } else if (!expiry.isAfter(java.time.LocalDateTime.now())) {
                    problems.add(item.getSkuCode() + " would already be expired (" + expiry.toLocalDate() + ").");
                }
            }
            if (part.isSerialRequired() && request.getSerialNumbersBySku() != null) {
                java.util.List<String> raw = request.getSerialNumbersBySku().get(item.getSkuCode());
                if (raw != null) {
                    java.util.List<String> cleaned = raw.stream()
                            .filter(s -> s != null && !s.isBlank()).map(String::trim).toList();
                    if (!cleaned.isEmpty() && cleaned.size() != item.getQuantity()) {
                        problems.add(item.getSkuCode() + " is serial-tracked — provide exactly "
                                + item.getQuantity() + " serial number(s), or leave blank to auto-generate.");
                    }
                }
            }
        }
        if (!problems.isEmpty()) {
            throw new IllegalArgumentException("ITM-BR-003: " + String.join(" ", problems));
        }

        for (MaterialReceiptItem item : receipt.getItems()) {
            Part part = parts.get(item);
            java.util.List<String> lineSerials = request.getSerialNumbersBySku() != null
                    ? request.getSerialNumbersBySku().get(item.getSkuCode())
                    : null;

            PartResponseDTO result = partService.addStock(
                    part.getId(),
                    item.getQuantity(),
                    null, // GRN-FR-004: ignored — addStock always generates its own batch number
                    request.getLocation(),
                    request.getManufacturedAt(),
                    request.getExpiryDate(),
                    null, // GRN-FR-001: always system-generated, never passed in
                    receipt.getChallanNumber(),
                    receipt.getSupplierName(),
                    receipt.getTransportName(),
                    request.getInspectionQty(),
                    receipt.getPoNumber(),
                    request.getHeatLotNumber(),
                    lineSerials
            );
            item.setGrnNumber(result.getGrnNumber());
            item.setBatchNumber(result.getBatchNumber());
            item.setLocation(request.getLocation());
            item.setManufacturedAt(request.getManufacturedAt());
            item.setExpiryDate(result.getExpiryDate());
            item.setInspectionQty(request.getInspectionQty());
            item.setHeatLotNumber(request.getHeatLotNumber());
            if (result.getCreatedSerialNumbers() != null && !result.getCreatedSerialNumbers().isEmpty()) {
                item.setSerialNumbers(String.join(", ", result.getCreatedSerialNumbers()));
            }

            // Only traceable to a PO when this receipt was raised against one (manual/ad-hoc
            // stock intake leaves poNumber blank) — nothing for procurement-service to update otherwise.
            if (receipt.getPoNumber() != null && !receipt.getPoNumber().isBlank()) {
                try {
                    inventoryProducer.sendMaterialReceivedEvent(MaterialReceivedEvent.builder()
                            .poNumber(receipt.getPoNumber())
                            .skuCode(item.getSkuCode())
                            .quantityReceived(item.getQuantity())
                            .grnNumber(result.getGrnNumber())
                            .build());
                } catch (Exception ex) {
                    log.warn("[KAFKA] MATERIAL_RECEIVED publish failed for PO={} sku={}: {}",
                            receipt.getPoNumber(), item.getSkuCode(), ex.getMessage());
                }
            }
        }

        receipt.setStatus(MaterialReceiptStatus.GRN_FORMED);
        receipt.setGrnFormedAt(java.time.LocalDateTime.now());
        MaterialReceipt saved = receiptRepository.save(receipt);
        log.info("[MATERIAL-RECEIPT] GRN formed from {} ({} item(s))", receipt.getMrNumber(), receipt.getItems().size());
        return mapper.toDTO(saved);
    }

    private MaterialReceipt findOrThrow(Long id) {
        return receiptRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Material Receipt not found: " + id));
    }


}
