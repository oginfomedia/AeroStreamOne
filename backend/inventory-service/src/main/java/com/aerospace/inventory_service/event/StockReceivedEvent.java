package com.aerospace.inventory_service.event;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

// This event did not exist in inventory-service — created to match
// notification-service's StockReceivedEvent fields exactly.
// Published by InventoryProducer.sendStockReceivedEvent()
// Consumed by NotificationConsumer.onStockReceived() on topic: stock-received-events

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StockReceivedEvent {
    private Long partId;
    private String partName;
    private String batchNumber;
    private int quantityReceived;
    private String supplier;
    private String location;
    private String receivedBy;
    // Added so qa-service can auto-queue FAI per real receipt (lot + PO) instead of per part master.
    private String skuCode;
    private String poNumber;
    private Boolean qcRequired;
    // "GRN" for a purchase receipt, "PRODUCTION" for finished goods from a Production Order.
    private String sourceType;
    // Standard unit cost of the part at receipt — reporting-service values inventory with it.
    private java.math.BigDecimal unitPrice;
    private String uom;
    // Engineering revision of the part at receipt — qa-service stamps it on the auto-queued FAI.
    private String partRevision;
}