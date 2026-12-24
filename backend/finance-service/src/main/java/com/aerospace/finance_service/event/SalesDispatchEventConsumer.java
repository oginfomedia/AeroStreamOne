package com.aerospace.finance_service.event;

import com.aerospace.finance_service.entity.PostingTriggerType;
import com.aerospace.finance_service.service.OrderToCashService;
import com.aerospace.finance_service.service.PostingEngine;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class SalesDispatchEventConsumer {

    private final PostingEngine postingEngine;
    private final OrderToCashService orderToCashService;

    @KafkaListener(topics = "sales-order-dispatched-events", groupId = "finance-service")
    public void onSalesOrderDispatched(SalesOrderDispatchedEvent event) {
        if (event.getTotalAmount() == null) {
            log.warn("SalesOrderDispatchedEvent for {} has no totalAmount — skipping revenue posting", event.getDispatchNumber());
            return;
        }
        log.info("Received SalesOrderDispatchedEvent for dispatch {}", event.getDispatchNumber());
        try {
            // customerId tags the debit (AR) line so AR aging / ledger can group by customer.
            try {
                postingEngine.postFromEvent(PostingTriggerType.SALES_DISPATCH_CONFIRMED,
                        event.getTotalAmount(), event.getCurrency(), "SALES_DISPATCH", event.getDispatchNumber(),
                        null, null, null, event.getCustomerId());
            } catch (com.aerospace.finance_service.exception.ResourceNotFoundException notSynced) {
                if (event.getCustomerId() == null || !String.valueOf(notSynced.getMessage()).startsWith("Customer ")) {
                    throw notSynced;
                }
                // Customer mirror not synced yet — still post the revenue, untagged, rather than lose it.
                log.warn("Customer {} not yet synced to finance — posting dispatch {} without counterparty",
                        event.getCustomerId(), event.getDispatchNumber());
                postingEngine.postFromEvent(PostingTriggerType.SALES_DISPATCH_CONFIRMED,
                        event.getTotalAmount(), event.getCurrency(), "SALES_DISPATCH", event.getDispatchNumber(),
                        null, null);
            }
        } catch (Exception ex) {
            log.error("Failed to post journal for SalesOrderDispatchedEvent dispatch={}: {}",
                    event.getDispatchNumber(), ex.getMessage(), ex);
        }
        try {
            orderToCashService.createAutoInvoiceFromDispatch(
                    event.getDispatchNumber(), event.getOrderNumber(),
                    event.getCustomerId(), event.getTotalAmount(), event.getCurrency());
        } catch (Exception ex) {
            log.warn("Could not auto-create AR invoice document for dispatch={}: {}",
                    event.getDispatchNumber(), ex.getMessage());
        }
    }
}
