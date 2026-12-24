package com.aerospace.finance_service.event;

import com.aerospace.finance_service.entity.PostingTriggerType;
import com.aerospace.finance_service.service.OrderToCashService;
import com.aerospace.finance_service.service.PostingEngine;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * RMA disposition CREDIT_RECOMMENDED in sales-service raises a credit memo. Configure a
 * posting rule for CUSTOMER_CREDIT_MEMO: Dr Sales Returns / Cr Accounts Receivable — the AR
 * (credit) line is tagged with the customer so AR aging nets the credit.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class CustomerCreditMemoEventConsumer {

    private final PostingEngine postingEngine;
    private final OrderToCashService orderToCashService;

    @KafkaListener(topics = "customer-credit-memo-created", groupId = "finance-service")
    public void onCreditMemo(CustomerCreditMemoEvent event) {
        if (event.getAmount() == null || event.getAmount().signum() <= 0) {
            log.warn("CustomerCreditMemoEvent {} has no positive amount — skipping", event.getCreditMemoNumber());
            return;
        }
        try {
            postingEngine.postFromEvent(PostingTriggerType.CUSTOMER_CREDIT_MEMO,
                    event.getAmount(), event.getCurrency(), "CREDIT_MEMO", event.getCreditMemoNumber(),
                    null, null, null, event.getCustomerId());
        } catch (Exception ex) {
            log.error("Failed to post credit memo {} (RMA {}): {}", event.getCreditMemoNumber(),
                    event.getRmaNumber(), ex.getMessage(), ex);
        }
        try {
            orderToCashService.recordCreditMemoFromEvent(
                    event.getCreditMemoNumber(), event.getRmaNumber(), event.getOrderNumber(),
                    event.getCustomerId(), event.getAmount(), event.getCurrency());
        } catch (Exception ex) {
            log.warn("Could not record AR credit memo document {}: {}", event.getCreditMemoNumber(), ex.getMessage());
        }
    }
}
