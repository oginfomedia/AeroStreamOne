package com.aerospace.reporting_service.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.aerospace.reporting_service.entity.InventoryFact;
import com.aerospace.reporting_service.event.StockReceivedEvent;
import com.aerospace.reporting_service.event.QAStatusChangedEvent;
import com.aerospace.reporting_service.event.MaterialIssuedEvent;
import com.aerospace.reporting_service.event.StockLowEvent;
import com.aerospace.reporting_service.repository.InventoryFactRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Component
@RequiredArgsConstructor
@Slf4j
public class InventoryEventConsumer {

    private final InventoryFactRepository inventoryFactRepository;
    private final com.aerospace.reporting_service.repository.PartDimensionRepository partDimensionRepository;
    private final ObjectMapper objectMapper;

    @KafkaListener(topics = "stock-received-events", containerFactory = "reportingKafkaListenerContainerFactory")
    public void handleStockReceived(String message) {
        try {
            StockReceivedEvent event = objectMapper.readValue(message, StockReceivedEvent.class);
            log.info("📦 Stock received: Part {} batch {}", event.getPartName(), event.getBatchNumber());
            // Upsert the part dimension and value the fact. unitPrice was never set before,
            // so every inventory-value report computed 0.0.
            Double unitPrice = event.getUnitPrice() != null ? event.getUnitPrice().doubleValue() : null;
            if (event.getPartId() != null) {
                com.aerospace.reporting_service.entity.PartDimension dim = partDimensionRepository
                        .findById(event.getPartId())
                        .orElseGet(() -> com.aerospace.reporting_service.entity.PartDimension.builder()
                                .partId(event.getPartId()).build());
                if (event.getPartName() != null) dim.setPartName(event.getPartName());
                if (event.getSkuCode() != null) dim.setSkuCode(event.getSkuCode());
                if (event.getUom() != null) dim.setUom(event.getUom());
                if (unitPrice != null) dim.setUnitPrice(unitPrice);
                dim.setLastUpdated(LocalDateTime.now());
                partDimensionRepository.save(dim);
                if (unitPrice == null) unitPrice = dim.getUnitPrice();
            }
            InventoryFact fact = InventoryFact.builder()
                    .partId(event.getPartId())
                    .partName(event.getPartName())
                    .batchNumber(event.getBatchNumber())
                    .quantity(event.getQuantityReceived())
                    .status("PENDING_QA")
                    .location(event.getLocation())
                    .unitPrice(unitPrice)
                    .lastUpdated(LocalDateTime.now())
                    .build();
            inventoryFactRepository.save(fact);
        } catch (Exception e) {
            log.error("Failed to parse stock-received message: {}", message, e);
        }
    }

    @KafkaListener(topics = "qa-status-changed-events", containerFactory = "reportingKafkaListenerContainerFactory")
    public void handleQAStatusChanged(String message) {
        try {
            QAStatusChangedEvent event = objectMapper.readValue(message, QAStatusChangedEvent.class);
            log.info("🔍 QA status changed for batch {}: {}", event.getBatchNumber(), event.getNewStatus());
            inventoryFactRepository.findByBatchNumber(event.getBatchNumber()).ifPresent(fact -> {
                fact.setStatus(event.getNewStatus());
                fact.setLastUpdated(LocalDateTime.now());
                inventoryFactRepository.save(fact);
            });
        } catch (Exception e) {
            log.error("Failed to parse QA status message: {}", message, e);
        }
    }

    @KafkaListener(topics = "material-issued-events", containerFactory = "reportingKafkaListenerContainerFactory")
    public void handleMaterialIssued(String message) {
        try {
            MaterialIssuedEvent event = objectMapper.readValue(message, MaterialIssuedEvent.class);
            log.info("🔧 Material issued: {} x {}", event.getPartName(), event.getQuantityIssued());
            inventoryFactRepository.findByBatchNumber(event.getBatchNumber()).ifPresent(fact -> {
                fact.setQuantity(fact.getQuantity() - event.getQuantityIssued());
                fact.setLastUpdated(LocalDateTime.now());
                inventoryFactRepository.save(fact);
            });
        } catch (Exception e) {
            log.error("Failed to parse material-issued message: {}", message, e);
        }
    }

    @KafkaListener(topics = "stock-low-events", containerFactory = "reportingKafkaListenerContainerFactory")
    public void handleStockLow(String message) {
        try {
            StockLowEvent event = objectMapper.readValue(message, StockLowEvent.class);
            log.info("⚠️ Stock low alert: Part {} has low stock on batch {}", event.getPartName(), event.getBatchNumber());
            inventoryFactRepository.findByBatchNumber(event.getBatchNumber()).ifPresent(fact -> {
                fact.setStatus("LOW_STOCK");
                fact.setLastUpdated(LocalDateTime.now());
                inventoryFactRepository.save(fact);
            });
        } catch (Exception e) {
            log.error("Failed to parse stock-low message: {}", message, e);
        }
    }
}