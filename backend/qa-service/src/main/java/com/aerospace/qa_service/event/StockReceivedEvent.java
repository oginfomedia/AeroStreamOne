package com.aerospace.qa_service.event;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

// Mirrors inventory-service's StockReceivedEvent, published on "stock-received-events"
// for every real receipt (GRN lot or finished goods from a Production Order).
// Previously this class mirrored PartCreatedEvent and the listener sat on "inventory.created",
// so FAI was queued when a part master was created — with no PO and no batch.
@Data
@NoArgsConstructor
@AllArgsConstructor
public class StockReceivedEvent {
    private Long partId;
    private String partName;
    private String batchNumber;
    private Integer quantityReceived;
    private String supplier;
    private String location;
    private String receivedBy;
    private String skuCode;
    private String poNumber;
    private Boolean qcRequired;
    private String sourceType; // GRN | PRODUCTION
    private String partRevision; // engineering revision at receipt (Module 1)
}
