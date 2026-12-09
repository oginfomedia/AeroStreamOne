package com.aerospace.production_service.event.consumer;

import com.aerospace.production_service.entity.ProductionMaterial;
import com.aerospace.production_service.entity.ProductionOrder;
import com.aerospace.production_service.event.KafkaTopics;
import com.aerospace.production_service.event.MaterialIssuedEvent;
import com.aerospace.production_service.repository.ProductionOrderRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Slf4j
@RequiredArgsConstructor
public class ProductionConsumer {

    private final ProductionOrderRepository productionOrderRepository;

    // Listens to inventory-service MATERIAL_ISSUED events.
    // Use this to track which parts have been drawn for a production order.
    @KafkaListener(
        topics = KafkaTopics.MATERIAL_ISSUED,
        containerFactory = "materialIssuedKafkaListenerContainerFactory"
    )
    @Transactional
    public void consumeMaterialIssued(
            @Payload MaterialIssuedEvent event,
            @Header(KafkaHeaders.RECEIVED_TOPIC) String topic,
            @Header(KafkaHeaders.RECEIVED_PARTITION) int partition,
            @Header(KafkaHeaders.OFFSET) long offset) {
        log.info("[KAFKA] MATERIAL_ISSUED received — partId={}, batch={}, qty={}, issuedTo={}",
                event.getPartId(), event.getBatchNumber(),
                event.getQuantityIssued(), event.getIssuedTo());

        if (event.getWorkOrderId() == null) {
            return; // ad-hoc issue, not tied to any Work Order / production order
        }

        // The event carries no business-level unique reference (inventory-service's
        // MaterialIssuedEvent has no issue/transaction number), so we dedup on the
        // Kafka delivery coordinate itself — unique per message and stable across
        // redeliveries of that same message (consumer restarts, retries, rebalances).
        String eventRef = topic + "-" + partition + "-" + offset;

        for (ProductionOrder order : productionOrderRepository.findByWorkOrderId(event.getWorkOrderId())) {
            order.getMaterials().stream()
                    .filter(m -> m.getPartId() != null && m.getPartId().equals(event.getPartId()))
                    .filter(m -> m.getStatus() == ProductionMaterial.MaterialStatus.PENDING)
                    .findFirst()
                    .ifPresent(material -> {
                        if (material.getAppliedMaterialIssueRefs().contains(eventRef)) {
                            log.info("[CONSUMER] Skipping already-applied material-issued event ref={} for ProductionOrder={} partId={}",
                                    eventRef, order.getPoNumber(), event.getPartId());
                            return;
                        }
                        material.getAppliedMaterialIssueRefs().add(eventRef);

                        int alreadyConsumed = material.getQuantityConsumed() != null ? material.getQuantityConsumed() : 0;
                        int newTotalConsumed = alreadyConsumed + event.getQuantityIssued();
                        material.setQuantityConsumed(newTotalConsumed);
                        material.setBatchNumber(event.getBatchNumber());
                        material.setMaterialIssueNumber(
                                appendIssueNumber(material.getMaterialIssueNumber(), event.getIssueNumber()));
                        if (newTotalConsumed >= material.getQuantityRequired()) {
                            material.setStatus(ProductionMaterial.MaterialStatus.CONSUMED);
                        }
                        productionOrderRepository.save(order);
                        log.info("[CONSUMER] MATERIAL_ISSUED → ProductionOrder={} partId={} consumed {}/{}",
                                order.getPoNumber(), event.getPartId(), newTotalConsumed, material.getQuantityRequired());
                    });
        }
    }

    // A BOM line can be filled by several partial issues (ISS-…-000001, then -000007),
    // so keep every issue number, comma-separated, without duplicates. Column is
    // varchar(255): if another number would overflow it, keep what fits and log it —
    // inventory-service's issue records remain the full source of truth.
    static String appendIssueNumber(String existing, String incoming) {
        if (incoming == null || incoming.isBlank()) {
            return existing;
        }
        String next = incoming.trim();
        if (existing == null || existing.isBlank()) {
            return next;
        }
        for (String part : existing.split(",")) {
            if (part.trim().equals(next)) {
                return existing;
            }
        }
        String combined = existing + "," + next;
        if (combined.length() > 255) {
            log.warn("[CONSUMER] materialIssueNumber full — not recording {} (already: {})", next, existing);
            return existing;
        }
        return combined;
    }

    // Listens to inventory-service STOCK_LOW events.
    // Use this to put related production orders ON_HOLD automatically.
    @KafkaListener(
        topics = KafkaTopics.STOCK_LOW,
        groupId = "production-stock-alert-group"
    )
    public void consumeStockLow(@Payload String rawEvent) {
        log.warn("[KAFKA] STOCK_LOW alert received — {}", rawEvent);
        // Future: parse event, find production orders using that partId,
        // flag them ON_HOLD and publish ProductionOrderOnHoldEvent.
    }
}
