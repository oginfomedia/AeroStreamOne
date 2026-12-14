package com.aerospace.sales_service.service.impl;

import com.aerospace.common.numbering.DocumentSequenceService;
import com.aerospace.sales_service.client.SalesResourceClient;
import com.aerospace.sales_service.client.dto.PartStockInfo;
import com.aerospace.sales_service.dto.ReturnAuthorizationRequestDTO;
import com.aerospace.sales_service.dto.ReturnAuthorizationResponseDTO;
import com.aerospace.sales_service.entity.ReturnAuthorization;
import com.aerospace.sales_service.entity.ReturnDisposition;
import com.aerospace.sales_service.entity.SalesOrder;
import com.aerospace.sales_service.exception.ResourceNotFoundException;
import com.aerospace.sales_service.repository.ReturnAuthorizationRepository;
import com.aerospace.sales_service.repository.SalesOrderRepository;
import com.aerospace.sales_service.service.ReturnAuthorizationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class ReturnAuthorizationServiceImpl implements ReturnAuthorizationService {

    private final ReturnAuthorizationRepository rmaRepository;
    private final SalesOrderRepository salesOrderRepository;
    private final DocumentSequenceService documentSequenceService;
    private final SalesResourceClient salesResourceClient;
    private final com.aerospace.sales_service.event.producer.SalesProducer salesProducer;

    @Override
    @Transactional
    public ReturnAuthorizationResponseDTO authorizeReturn(ReturnAuthorizationRequestDTO dto, String requestedBy) {
        SalesOrder order = salesOrderRepository.findById(dto.getSalesOrderId())
                .orElseThrow(() -> new ResourceNotFoundException("Sales order not found with ID: " + dto.getSalesOrderId()));

        ReturnAuthorization rma = ReturnAuthorization.builder()
                .rmaNumber(documentSequenceService.generate("RMA"))
                .salesOrder(order)
                .partId(dto.getPartId()).partNumber(dto.getPartNumber())
                .quantity(dto.getQuantity())
                .reasonCode(dto.getReasonCode()).reasonDescription(dto.getReasonDescription())
                .requestedBy(requestedBy)
                .disposition(ReturnDisposition.PENDING_INSPECTION)
                .build();
        ReturnAuthorization saved = rmaRepository.save(rma);
        log.info("[RMA] Authorized — rmaNumber={}, orderNumber={}, partNumber={}, qty={}",
                saved.getRmaNumber(), order.getOrderNumber(), saved.getPartNumber(), saved.getQuantity());
        return toDTO(saved);
    }

    @Override
    @Transactional
    public ReturnAuthorizationResponseDTO receiveReturn(Long rmaId, String location) {
        ReturnAuthorization rma = findOrThrow(rmaId);
        if (rma.getReceivedBatchNumber() != null) {
            throw new IllegalStateException("This return has already been received (batch " + rma.getReceivedBatchNumber() + ")");
        }
        PartStockInfo stock = salesResourceClient.receiveReturnStock(
                rma.getPartId(), rma.getQuantity(), location, "RETURN-" + rma.getRmaNumber());
        rma.setReceivedBatchNumber(stock.getBatchNumber());
        log.info("[RMA] Received — rmaNumber={}, batch={}, landedStatus={}",
                rma.getRmaNumber(), stock.getBatchNumber(), stock.getStatus());
        return toDTO(rmaRepository.save(rma));
    }

    @Override
    @Transactional
    public ReturnAuthorizationResponseDTO inspectAndDispose(Long rmaId, ReturnDisposition disposition, String inspectedBy, String notes) {
        ReturnAuthorization rma = findOrThrow(rmaId);
        if (rma.getDisposition() != ReturnDisposition.PENDING_INSPECTION) {
            throw new IllegalStateException("This return has already been inspected (current: " + rma.getDisposition() + ")");
        }
        if (rma.getReceivedBatchNumber() == null) {
            throw new IllegalStateException("This return must be received before it can be inspected");
        }

        // Disposition decides what happens to the physical stock — the system doesn't
        // guess, a person decides, and this just carries out whatever they decided.
        switch (disposition) {
            case ACCEPTED -> salesResourceClient.approveReturnedStock(rma.getPartId(), rma.getReceivedBatchNumber(), notes);
            case REJECTED -> salesResourceClient.rejectReturnedStock(rma.getPartId(), rma.getReceivedBatchNumber(), notes);
            case REPAIR -> {
                // Returned unit is nonconforming: REJECTED in inventory auto-raises an NCR, and
                // MRB disposition REWORK sends it back through QA re-inspection before reuse.
                salesResourceClient.rejectReturnedStock(rma.getPartId(), rma.getReceivedBatchNumber(),
                        "RMA " + rma.getRmaNumber() + " REPAIR: " + (notes != null ? notes : ""));
            }
            case REPLACE -> {
                // Quarantine the returned unit (NCR) and re-open the order line so a free-of-charge
                // replacement ships through the normal allocate -> pick -> pack -> ship flow.
                salesResourceClient.rejectReturnedStock(rma.getPartId(), rma.getReceivedBatchNumber(),
                        "RMA " + rma.getRmaNumber() + " REPLACE: " + (notes != null ? notes : ""));
                reopenLineForReplacement(rma);
            }
            case CREDIT_RECOMMENDED -> {
                // Returned unit goes to NCR/MRB (MRB may still USE_AS_IS it), and the customer is
                // credited: a credit memo is posted to finance against their AR.
                salesResourceClient.rejectReturnedStock(rma.getPartId(), rma.getReceivedBatchNumber(),
                        "RMA " + rma.getRmaNumber() + " CREDIT: " + (notes != null ? notes : ""));
                raiseCreditMemo(rma);
            }
            case PENDING_INSPECTION -> throw new IllegalArgumentException("PENDING_INSPECTION is not a valid inspection outcome");
        }

        rma.setDisposition(disposition);
        rma.setInspectedBy(inspectedBy);
        rma.setInspectedAt(java.time.LocalDateTime.now());
        rma.setInspectionNotes(notes);
        log.info("[RMA] Inspected — rmaNumber={}, disposition={}", rma.getRmaNumber(), disposition);
        return toDTO(rmaRepository.save(rma));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ReturnAuthorizationResponseDTO> listReturns(String disposition) {
        List<ReturnAuthorization> rmas = disposition == null
                ? rmaRepository.findAll()
                : rmaRepository.findByDisposition(ReturnDisposition.valueOf(disposition));
        return rmas.stream().map(this::toDTO).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public ReturnAuthorizationResponseDTO getById(Long id) {
        return toDTO(findOrThrow(id));
    }

    private com.aerospace.sales_service.entity.SalesOrderLine findLine(ReturnAuthorization rma) {
        return rma.getSalesOrder().getLines().stream()
                .filter(l -> java.util.Objects.equals(l.getPartId(), rma.getPartId()))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Order " + rma.getSalesOrder().getOrderNumber()
                        + " has no line for part " + rma.getPartNumber() + "."));
    }

    private void reopenLineForReplacement(ReturnAuthorization rma) {
        SalesOrder order = rma.getSalesOrder();
        com.aerospace.sales_service.entity.SalesOrderLine line = findLine(rma);
        int qty = Math.min(rma.getQuantity(), line.getQuantityShipped() != null ? line.getQuantityShipped() : 0);
        if (qty <= 0) {
            throw new IllegalStateException("Nothing was shipped on this order line, so there is nothing to replace.");
        }
        line.setQuantityShipped(line.getQuantityShipped() - qty);
        line.setQuantityAllocated(Math.max(0, line.getQuantityAllocated() - qty));
        line.setReplacementQtyPending((line.getReplacementQtyPending() != null ? line.getReplacementQtyPending() : 0) + qty);
        order.setStatus(com.aerospace.sales_service.entity.SalesOrderStatus.CONFIRMED); // ready to allocate again
        salesOrderRepository.save(order);
        log.info("[RMA] {} REPLACE — reopened {} unit(s) on order {} for a no-charge replacement",
                rma.getRmaNumber(), qty, order.getOrderNumber());
    }

    private void raiseCreditMemo(ReturnAuthorization rma) {
        SalesOrder order = rma.getSalesOrder();
        com.aerospace.sales_service.entity.SalesOrderLine line = findLine(rma);
        java.math.BigDecimal fullLine = line.getLineTotal() != null ? line.getLineTotal()
                : line.getUnitPrice().multiply(java.math.BigDecimal.valueOf(line.getQuantity()));
        java.math.BigDecimal amount = fullLine.multiply(java.math.BigDecimal.valueOf(rma.getQuantity()))
                .divide(java.math.BigDecimal.valueOf(line.getQuantity()), 2, java.math.RoundingMode.HALF_UP);
        String currency = order.getCustomer().getCurrency() != null && !order.getCustomer().getCurrency().isBlank()
                ? order.getCustomer().getCurrency().trim().toUpperCase() : "INR";
        String memo = documentSequenceService.generate("CM");
        rma.setCreditMemoNumber(memo);
        rma.setCreditAmount(amount);
        com.aerospace.sales_service.event.CustomerCreditMemoEvent event =
                com.aerospace.sales_service.event.CustomerCreditMemoEvent.builder()
                        .creditMemoNumber(memo).rmaNumber(rma.getRmaNumber())
                        .orderNumber(order.getOrderNumber()).customerId(order.getCustomer().getId())
                        .amount(amount).currency(currency).build();
        // Publish only once the RMA commits.
        org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                new org.springframework.transaction.support.TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        salesProducer.sendCustomerCreditMemo(event);
                    }
                });
        log.info("[RMA] {} CREDIT — credit memo {} for {} {}", rma.getRmaNumber(), memo, amount, currency);
    }

    private ReturnAuthorization findOrThrow(Long id) {
        return rmaRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Return authorization not found with ID: " + id));
    }

    private ReturnAuthorizationResponseDTO toDTO(ReturnAuthorization r) {
        return ReturnAuthorizationResponseDTO.builder()
                .id(r.getId())
                .rmaNumber(r.getRmaNumber())
                .salesOrderId(r.getSalesOrder().getId())
                .orderNumber(r.getSalesOrder().getOrderNumber())
                .partId(r.getPartId())
                .partNumber(r.getPartNumber())
                .quantity(r.getQuantity())
                .reasonCode(r.getReasonCode())
                .reasonDescription(r.getReasonDescription())
                .disposition(r.getDisposition())
                .receivedBatchNumber(r.getReceivedBatchNumber())
                .inspectedBy(r.getInspectedBy())
                .inspectedAt(r.getInspectedAt())
                .inspectionNotes(r.getInspectionNotes())
                .creditMemoNumber(r.getCreditMemoNumber())
                .creditAmount(r.getCreditAmount())
                .requestedBy(r.getRequestedBy())
                .createdAt(r.getCreatedAt())
                .build();
    }
}
