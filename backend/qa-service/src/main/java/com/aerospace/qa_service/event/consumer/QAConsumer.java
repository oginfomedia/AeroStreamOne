package com.aerospace.qa_service.event.consumer;

import com.aerospace.qa_service.event.QAKafkaTopics;
import com.aerospace.qa_service.event.StockReceivedEvent;
import com.aerospace.qa_service.service.FaiService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class QAConsumer {

    private final FaiService faiService;

    @KafkaListener(topics = QAKafkaTopics.INVENTORY_STOCK_RECEIVED, groupId = "qa-group")
    public void onStockReceived(StockReceivedEvent event) {
        if (event == null || event.getPartId() == null) {
            log.warn("QA QUEUE: ignoring stock-received event without partId");
            return;
        }
        log.info("QA QUEUE: New batch pending inspection — Part: '{}' (ID: {}), SKU: {}, Batch: {}, PO: {}",
                 event.getPartName(), event.getPartId(), event.getSkuCode(),
                 event.getBatchNumber(), event.getPoNumber());

        // Only QC-controlled parts need a First Article; non-QC stock goes straight to APPROVED.
        if (Boolean.FALSE.equals(event.getQcRequired())) {
            return;
        }
        // Auto-queue a PENDING First Article Inspection the first time this part is
        // actually received — idempotent; carries the real batch and PO for AS9102 traceability.
        try {
            faiService.autoQueueIfFirstArticle(event.getPartId(), event.getPartName(), event.getSkuCode(),
                    event.getBatchNumber(), event.getPoNumber(), event.getPartRevision());
        } catch (Exception ex) {
            log.warn("[FAI] Failed to auto-queue first article for partId={}: {}", event.getPartId(), ex.getMessage());
        }
    }
}
