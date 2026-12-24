package com.aerospace.finance_service.event;

import com.aerospace.finance_service.service.OrderToCashService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Raises the AR invoice (and its AR/revenue journal, under the normal approval rules) when
 * sales-service bills a contract milestone. Failures propagate so the Kafka error handler
 * retries and finally dead-letters the event instead of silently losing a billed milestone.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ContractMilestoneBilledEventConsumer {

    private final OrderToCashService orderToCashService;
    private final com.aerospace.finance_service.repository.CustomerReferenceRepository customerReferenceRepository;

    @KafkaListener(topics = "contract-milestone-billed", groupId = "finance-service")
    public void onMilestoneBilled(ContractMilestoneBilledEvent event) {
        log.info("Received ContractMilestoneBilledEvent {} for contract {}", event.getInvoiceRef(), event.getContractNumber());
        // The customer-registered event may not have arrived yet (separate topic, no ordering):
        // create the mirror from the identity carried on this event instead of failing the invoice.
        if (event.getCustomerId() != null && event.getCustomerName() != null
                && !customerReferenceRepository.existsById(event.getCustomerId())) {
            log.info("Customer {} not yet synced — creating mirror from milestone event", event.getCustomerId());
            customerReferenceRepository.save(com.aerospace.finance_service.entity.CustomerReference.builder()
                    .id(event.getCustomerId()).customerName(event.getCustomerName())
                    .customerCode(event.getCustomerCode()).status("ACTIVE").registeredBy("contract-milestone-sync").build());
        }
        orderToCashService.createInvoiceFromContractMilestone(event.getInvoiceRef(), event.getContractNumber(),
                event.getMilestoneCode(), event.getDescription(), event.getCustomerId(), event.getAmount(), event.getCurrency());
    }
}
