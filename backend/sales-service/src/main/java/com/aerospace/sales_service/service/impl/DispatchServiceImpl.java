package com.aerospace.sales_service.service.impl;

import com.aerospace.common.numbering.DocumentSequenceService;
import com.aerospace.sales_service.client.SalesResourceClient;
import com.aerospace.sales_service.client.dto.PartStockInfo;
import com.aerospace.sales_service.client.dto.QaCocInfo;
import com.aerospace.sales_service.client.dto.QaFaiInfo;
import com.aerospace.sales_service.client.dto.StockBalanceInfo;
import com.aerospace.sales_service.dto.DispatchLineResponseDTO;
import com.aerospace.sales_service.dto.DispatchResponseDTO;
import com.aerospace.sales_service.dto.TraceabilityPacketDTO;
import com.aerospace.sales_service.entity.AllocationStatus;
import com.aerospace.sales_service.entity.Dispatch;
import com.aerospace.sales_service.entity.DispatchLine;
import com.aerospace.sales_service.entity.DispatchStatus;
import com.aerospace.sales_service.entity.SalesOrder;
import com.aerospace.sales_service.entity.SalesOrderAllocation;
import com.aerospace.sales_service.entity.SalesOrderLine;
import com.aerospace.sales_service.entity.SalesOrderStatus;
import com.aerospace.sales_service.event.producer.SalesProducer;
import com.aerospace.sales_service.exception.ResourceNotFoundException;
import com.aerospace.sales_service.repository.DispatchRepository;
import com.aerospace.sales_service.repository.SalesOrderAllocationRepository;
import com.aerospace.sales_service.repository.SalesOrderRepository;
import com.aerospace.sales_service.service.DispatchService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class DispatchServiceImpl implements DispatchService {

    private final DispatchRepository dispatchRepository;
    private final SalesOrderRepository salesOrderRepository;
    private final SalesOrderAllocationRepository allocationRepository;
    private final DocumentSequenceService documentSequenceService;
    private final SalesResourceClient salesResourceClient;
    private final SalesProducer salesProducer;

    // A pick list tells someone what to physically go grab off the shelves — one line
    // per SalesOrderLine, for whatever quantity was actually allocated to it.
    @Override
    @Transactional
    public DispatchResponseDTO createPickList(Long orderId) {
        SalesOrder order = findOrderOrThrow(orderId);
        if (order.getStatus() != SalesOrderStatus.ALLOCATED) {
            throw new IllegalStateException(
                    "Order must be fully ALLOCATED before a pick list can be created (current: " + order.getStatus() + ")");
        }

        Dispatch dispatch = Dispatch.builder()
                .dispatchNumber(documentSequenceService.generate("DISP"))
                .salesOrder(order)
                .status(DispatchStatus.PENDING)
                .build();
        // Pick only what is allocated AND not yet shipped (ACTIVE allocations). Using the
        // cumulative quantityAllocated re-picked already-shipped units on any second
        // dispatch (e.g. an RMA replacement).
        List<DispatchLine> lines = order.getLines().stream()
                .map(l -> {
                    int open = allocationRepository
                            .findBySalesOrderLineIdAndStatus(l.getId(), AllocationStatus.ACTIVE).stream()
                            .mapToInt(a -> a.getQuantity() != null ? a.getQuantity() : 0).sum();
                    return open <= 0 ? null : DispatchLine.builder()
                            .dispatch(dispatch).salesOrderLineId(l.getId())
                            .partId(l.getPartId()).partNumber(l.getPartNumber())
                            .quantity(open)
                            .build();
                })
                .filter(java.util.Objects::nonNull)
                .toList();
        if (lines.isEmpty()) {
            throw new IllegalStateException("Nothing left to pick: every allocated unit on order "
                    + order.getOrderNumber() + " has already been shipped.");
        }
        dispatch.setLines(lines);

        order.setStatus(SalesOrderStatus.IN_FULFILLMENT);
        salesOrderRepository.save(order);

        Dispatch saved = dispatchRepository.save(dispatch);
        log.info("[DISPATCH] Pick list created — dispatchNumber={}, orderNumber={}",
                saved.getDispatchNumber(), order.getOrderNumber());
        return toDTO(saved);
    }

    // Just records that a human checked the box contents match the order before
    // sealing it — no inventory or order-status side effects yet.
    @Override
    @Transactional
    public DispatchResponseDTO markPacked(Long dispatchId, String packedBy) {
        Dispatch dispatch = findOrThrow(dispatchId);
        if (dispatch.getStatus() != DispatchStatus.PENDING) {
            throw new IllegalStateException("Dispatch must be PENDING before it can be packed (current: " + dispatch.getStatus() + ")");
        }
        validateShippingReleaseGate(dispatch);
        dispatch.setStatus(DispatchStatus.PACKED);
        dispatch.setPackedBy(packedBy);
        dispatch.setPackedAt(LocalDateTime.now());
        return toDTO(dispatchRepository.save(dispatch));
    }

    @Override
    @Transactional
    public DispatchResponseDTO confirmDispatch(Long dispatchId, String carrierName, String trackingNumber, String dispatchedBy) {
        Dispatch dispatch = findOrThrow(dispatchId);
        if (dispatch.getStatus() != DispatchStatus.PACKED) {
            throw new IllegalStateException("Dispatch must be PACKED before it can be confirmed (current: " + dispatch.getStatus() + ")");
        }
        // Re-checked at dispatch: a FAI/CoC could have been voided between pack and ship.
        validateShippingReleaseGate(dispatch);

        SalesOrder order = dispatch.getSalesOrder();
        for (DispatchLine line : dispatch.getLines()) {
            // Consume the EXACT batches recorded at allocation time — not a fresh
            // FIFO/FEFO pick — so what actually leaves the building matches what was
            // promised/reserved for this specific order.
            List<SalesOrderAllocation> activeAllocations =
                    allocationRepository.findBySalesOrderLineIdAndStatus(line.getSalesOrderLineId(), AllocationStatus.ACTIVE);
            for (SalesOrderAllocation allocation : activeAllocations) {
                salesResourceClient.consumeStock(allocation.getPartId(), allocation.getBatchNumber(), allocation.getQuantity());
                allocation.setStatus(AllocationStatus.SHIPPED);
                allocationRepository.save(allocation);
            }

            order.getLines().stream()
                    .filter(l -> l.getId().equals(line.getSalesOrderLineId()))
                    .findFirst()
                    .ifPresent(soLine -> soLine.setQuantityShipped(soLine.getQuantityShipped() + line.getQuantity()));
        }

        dispatch.setStatus(DispatchStatus.DISPATCHED);
        dispatch.setCarrierName(carrierName);
        dispatch.setTrackingNumber(trackingNumber);
        dispatch.setDispatchedBy(dispatchedBy);
        dispatch.setDispatchedAt(LocalDateTime.now());
        Dispatch saved = dispatchRepository.save(dispatch);

        boolean fullyShipped = order.getLines().stream()
                .allMatch(l -> l.getQuantityShipped() >= l.getQuantity());
        order.setStatus(fullyShipped ? SalesOrderStatus.DISPATCHED : SalesOrderStatus.IN_FULFILLMENT);
        java.math.BigDecimal dispatchValue = dispatchValue(order, saved); // also consumes pending replacement qty
        salesOrderRepository.save(order);

        // Value only what THIS dispatch ships (a partial shipment used to post the whole
        // order total every time, so revenue / AR was multiplied by the number of dispatches),
        // in the customer's own currency instead of a hard-coded "INR".
        String currency = order.getCustomer().getCurrency() != null && !order.getCustomer().getCurrency().isBlank()
                ? order.getCustomer().getCurrency().trim().toUpperCase() : "INR";
        salesProducer.sendSalesOrderDispatched(order.getId(), order.getOrderNumber(),
                saved.getDispatchNumber(), saved.getTrackingNumber(), order.getCustomer().getId(), dispatchedBy,
                dispatchValue, currency);
        log.info("[DISPATCH] Confirmed — dispatchNumber={}, orderNumber={}, tracking={}",
                saved.getDispatchNumber(), order.getOrderNumber(), trackingNumber);
        return toDTO(saved);
    }

    // Pro-rata value of the lines in this dispatch: lineTotal (after discount + tax) x shipped / ordered.
    private java.math.BigDecimal dispatchValue(SalesOrder order, Dispatch dispatch) {
        java.math.BigDecimal total = java.math.BigDecimal.ZERO;
        for (DispatchLine line : dispatch.getLines()) {
            SalesOrderLine soLine = order.getLines().stream()
                    .filter(l -> l.getId().equals(line.getSalesOrderLineId()))
                    .findFirst().orElse(null);
            if (soLine == null || line.getQuantity() == null || soLine.getQuantity() == null
                    || soLine.getQuantity() == 0) continue;
            java.math.BigDecimal fullLine = soLine.getLineTotal() != null ? soLine.getLineTotal()
                    : soLine.getUnitPrice().multiply(java.math.BigDecimal.valueOf(soLine.getQuantity()));
            // RMA REPLACE units go out free of charge — don't bill them a second time.
            int pendingReplacement = soLine.getReplacementQtyPending() != null ? soLine.getReplacementQtyPending() : 0;
            int freeQty = Math.min(pendingReplacement, line.getQuantity());
            soLine.setReplacementQtyPending(pendingReplacement - freeQty);
            int chargeable = line.getQuantity() - freeQty;
            if (chargeable <= 0) continue;
            total = total.add(fullLine.multiply(java.math.BigDecimal.valueOf(chargeable))
                    .divide(java.math.BigDecimal.valueOf(soLine.getQuantity()), 2, java.math.RoundingMode.HALF_UP));
        }
        return total;
    }

    @Override
    @Transactional(readOnly = true)
    public List<DispatchResponseDTO> listByOrder(Long orderId) {
        return dispatchRepository.findBySalesOrder_Id(orderId).stream().map(this::toDTO).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public DispatchResponseDTO getById(Long id) {
        return toDTO(findOrThrow(id));
    }

    // AS9100 shipping gate: blocks PACKED and DISPATCHED if a QC-controlled part lacks a
    // COMPLETE + CONFORMING FAI, or if any batch of a QC-controlled part has no issued CoC.
    private void validateShippingReleaseGate(Dispatch dispatch) {
        for (DispatchLine line : dispatch.getLines()) {
            String partLabel = line.getPartNumber() != null ? line.getPartNumber() : "#" + line.getPartId();
            PartStockInfo part = salesResourceClient.getPartStock(line.getPartId());
            List<QaFaiInfo> fais = salesResourceClient.getFaisByPart(line.getPartId());

            boolean faiRequired = part.isQcRequired() || !fais.isEmpty();
            if (faiRequired) {
                boolean hasConformingFai = fais.stream()
                        .anyMatch(f -> "COMPLETE".equals(f.getStatus()) && "CONFORMING".equals(f.getOverallResult()));
                if (!hasConformingFai) {
                    throw new IllegalStateException("Shipping gate blocked: Part " + partLabel
                            + " has no COMPLETE CONFORMING First Article Inspection (FAI).");
                }
            }

            List<SalesOrderAllocation> activeAllocations = allocationRepository
                    .findBySalesOrderLineIdAndStatus(line.getSalesOrderLineId(), AllocationStatus.ACTIVE);
            if (activeAllocations.isEmpty()) {
                throw new IllegalStateException("Shipping gate blocked: No active batch allocations for part " + partLabel + ".");
            }

            if (part.isQcRequired()) {
                for (SalesOrderAllocation alloc : activeAllocations) {
                    boolean hasCoc = salesResourceClient.getCocsByBatch(alloc.getBatchNumber()).stream()
                            .anyMatch(c -> line.getPartId().equals(c.getPartId()));
                    if (!hasCoc) {
                        throw new IllegalStateException("Shipping gate blocked: Batch " + alloc.getBatchNumber()
                                + " for part " + partLabel + " has no issued Certificate of Conformance (CoC).");
                    }
                }
            }
        }
    }

    @Override
    @Transactional(readOnly = true)
    public TraceabilityPacketDTO getTraceabilityPacket(Long dispatchId) {
        Dispatch dispatch = findOrThrow(dispatchId);
        SalesOrder order = dispatch.getSalesOrder();
        List<TraceabilityPacketDTO.TraceabilityBatchItem> items = new ArrayList<>();

        for (DispatchLine line : dispatch.getLines()) {
            PartStockInfo part = salesResourceClient.getPartStock(line.getPartId());
            QaFaiInfo conformingFai = salesResourceClient.getFaisByPart(line.getPartId()).stream()
                    .filter(f -> "COMPLETE".equals(f.getStatus()) && "CONFORMING".equals(f.getOverallResult()))
                    .findFirst()
                    .orElse(null);

            // ACTIVE before dispatch, SHIPPED after — the packet works in both states.
            List<SalesOrderAllocation> allocations = allocationRepository.findBySalesOrderLineIdAndStatusIn(
                    line.getSalesOrderLineId(), List.of(AllocationStatus.ACTIVE, AllocationStatus.SHIPPED));

            for (SalesOrderAllocation alloc : allocations) {
                QaCocInfo coc = salesResourceClient.getCocsByBatch(alloc.getBatchNumber()).stream()
                        .filter(c -> line.getPartId().equals(c.getPartId()))
                        .findFirst()
                        .orElse(null);
                StockBalanceInfo balanceMatch = part.getBalances() == null ? null
                        : part.getBalances().stream()
                            .filter(b -> alloc.getBatchNumber().equals(b.getBatchNumber()))
                            .findFirst().orElse(null);

                items.add(TraceabilityPacketDTO.TraceabilityBatchItem.builder()
                        .partId(line.getPartId())
                        .partNumber(line.getPartNumber() != null ? line.getPartNumber() : part.getSerialNumber())
                        .partName(part.getName())
                        .batchNumber(alloc.getBatchNumber())
                        .quantity(alloc.getQuantity())
                        // Fall back to the CoC's PO when the batch row is gone from inventory (fully consumed).
                        .sourcePoNumber(balanceMatch != null && balanceMatch.getPoNumber() != null
                                ? balanceMatch.getPoNumber() : coc != null ? coc.getPoNumber() : null)
                        .expiryDate(balanceMatch != null ? balanceMatch.getExpiryDate() : null)
                        .coc(coc)
                        .fai(conformingFai)
                        .build());
            }
        }

        return TraceabilityPacketDTO.builder()
                .dispatchId(dispatch.getId())
                .dispatchNumber(dispatch.getDispatchNumber())
                .dispatchStatus(dispatch.getStatus())
                .orderNumber(order.getOrderNumber())
                .customerName(order.getCustomer() != null ? order.getCustomer().getName() : null)
                .carrierName(dispatch.getCarrierName())
                .trackingNumber(dispatch.getTrackingNumber())
                .packedBy(dispatch.getPackedBy())
                .packedAt(dispatch.getPackedAt())
                .dispatchedBy(dispatch.getDispatchedBy())
                .dispatchedAt(dispatch.getDispatchedAt())
                .generatedAt(LocalDateTime.now())
                .items(items)
                .build();
    }

    private SalesOrder findOrderOrThrow(Long id) {
        return salesOrderRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Sales order not found with ID: " + id));
    }

    private Dispatch findOrThrow(Long id) {
        return dispatchRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Dispatch not found with ID: " + id));
    }

    private DispatchResponseDTO toDTO(Dispatch d) {
        List<DispatchLineResponseDTO> lineDTOs = d.getLines().stream()
                .map(l -> DispatchLineResponseDTO.builder()
                        .id(l.getId()).salesOrderLineId(l.getSalesOrderLineId())
                        .partId(l.getPartId()).partNumber(l.getPartNumber()).quantity(l.getQuantity())
                        .build())
                .toList();
        return DispatchResponseDTO.builder()
                .id(d.getId())
                .dispatchNumber(d.getDispatchNumber())
                .salesOrderId(d.getSalesOrder().getId())
                .orderNumber(d.getSalesOrder().getOrderNumber())
                .status(d.getStatus())
                .carrierName(d.getCarrierName())
                .trackingNumber(d.getTrackingNumber())
                .packedBy(d.getPackedBy())
                .dispatchedBy(d.getDispatchedBy())
                .packedAt(d.getPackedAt())
                .dispatchedAt(d.getDispatchedAt())
                .lines(lineDTOs)
                .createdAt(d.getCreatedAt())
                .build();
    }
}
