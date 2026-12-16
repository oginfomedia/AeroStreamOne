package com.aerospace.inventory_service.event.producer;

import com.aerospace.inventory_service.event.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class InventoryProducer {

    private final KafkaTemplate<String, Object> kafkaTemplate;

    // ── PART CREATED ─────────────────────────────────────────────────────────
    // Topic: part-created-events
    // Also publishes to inventory.created for internal consumers (InventoryConsumer)

    public void sendCreatedEvent(PartCreatedEvent event) {
        log.info("[KAFKA] Publishing PART_CREATED for partId={}", event.getPartId());
        kafkaTemplate.send(KafkaTopics.PART_CREATED, String.valueOf(event.getPartId()), event);
        kafkaTemplate.send(KafkaTopics.INVENTORY_CREATED, String.valueOf(event.getPartId()), event);
    }

    // ── STOCK RECEIVED ────────────────────────────────────────────────────────
    // Topic: stock-received-events

    public void sendStockReceivedEvent(StockReceivedEvent event) {
        log.info("[KAFKA] Publishing STOCK_RECEIVED for partId={}", event.getPartId());
        kafkaTemplate.send(KafkaTopics.STOCK_RECEIVED, String.valueOf(event.getPartId()), event);
    }

    // ── DOCUMENT PENDING RELEASE ────────────────────────────────────────────
    // Topic: document-pending-release-events

    public void sendDocumentPendingReleaseEvent(DocumentPendingReleaseEvent event) {
        log.info("[KAFKA] Publishing DOCUMENT_PENDING_RELEASE for docNumber={}", event.getDocNumber());
        kafkaTemplate.send(KafkaTopics.DOCUMENT_PENDING_RELEASE, event.getDocNumber(), event);
    }

    // ── STOCK LOW ─────────────────────────────────────────────────────────────
    // Topic: stock-low-events

    public void sendLowStockEvent(StockLowEvent event) {
        log.info("[KAFKA] Publishing STOCK_LOW for partId={}", event.getPartId());
        kafkaTemplate.send(KafkaTopics.STOCK_LOW, String.valueOf(event.getPartId()), event);
    }

    // ── MATERIAL ISSUED ───────────────────────────────────────────────────────
    // Topic: material-issued-events

    public void sendMaterialIssuedEvent(MaterialIssuedEvent event) {
        log.info("[KAFKA] Publishing MATERIAL_ISSUED for partId={}", event.getPartId());
        kafkaTemplate.send(KafkaTopics.MATERIAL_ISSUED, String.valueOf(event.getPartId()), event);
    }

    // ── QA STATUS CHANGED ─────────────────────────────────────────────────────
    // Topic: qa-status-changed-events

    public void sendQAStatusChangedEvent(QAStatusChangedEvent event) {
        log.info("[KAFKA] Publishing QA_STATUS_CHANGED for partId={} status={}",
                event.getPartId(), event.getNewStatus());
        kafkaTemplate.send(KafkaTopics.QA_STATUS_CHANGED, String.valueOf(event.getPartId()), event);
    }

    // Convenience overload — builds minimal event from raw fields
    public void sendQAStatusChangedEvent(Long partId, String batchNumber, String status) {
        sendQAStatusChangedEvent(QAStatusChangedEvent.builder()
                .partId(partId)
                .batchNumber(batchNumber)
                .newStatus(status)
                .decision(status)
                .build());
    }

    // ── MATERIAL SHORTAGE ─────────────────────────────────────────────────────
    // Topic: material-shortage-events — consumed by procurement-service to auto-raise a DRAFT PO

    public void sendMaterialShortageEvent(MaterialShortageEvent event) {
        log.info("[KAFKA] Publishing MATERIAL_SHORTAGE for partId={} woNumber={} shortfall={}",
                event.getPartId(), event.getWoNumber(), event.getShortfallQty());
        kafkaTemplate.send(KafkaTopics.MATERIAL_SHORTAGE, String.valueOf(event.getPartId()), event);
    }

    // ── MATERIAL RECEIVED ─────────────────────────────────────────────────────
    // Topic: material-received-events — consumed by procurement-service to accumulate
    // received quantity against the PO line and auto-transition PO status.

    public void sendMaterialReceivedEvent(MaterialReceivedEvent event) {
        log.info("[KAFKA] Publishing MATERIAL_RECEIVED for PO={} sku={} qty={}",
                event.getPoNumber(), event.getSkuCode(), event.getQuantityReceived());
        kafkaTemplate.send(KafkaTopics.MATERIAL_RECEIVED, event.getPoNumber(), event);
    }

    // --─ VENDOR RETURN ─────────────────────────────────────────────────────
    // Topic: vendor-return-events — consumed by procurement-service to auto-raise a Debit Note
    //and notification-service to alert the team.
    public void sendVendorReturnEvent(VendorReturnEvent event) {
        log.info("[KAFKA] Publishing VENDOR_RETURN for partId={} ncrNumber={} qty={}",
                event.getPartId(), event.getNcrNumber(), event.getQuantity());
        kafkaTemplate.send(KafkaTopics.VENDOR_RETURN, String.valueOf(event.getPartId()), event);
    }

    public void sendCapaEvent(CapaEvent event) {
        log.info("[KAFKA] Publishing CAPA_EVENT for capaNumber={} {} -> {}",
                event.getCapaNumber(), event.getFromStatus(), event.getToStatus());
        kafkaTemplate.send(KafkaTopics.CAPA_EVENT, String.valueOf(event.getId()), event);
    }
}