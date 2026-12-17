package com.aerospace.inventory_service.dto;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

// Applied uniformly to every item on the MaterialReceipt when the GRN is formed —
// mirrors the single shared location/expiry the old direct-from-PO GRN form used.
@Data
public class FormGrnRequest {
    private String location;
    private LocalDateTime expiryDate;
    private LocalDateTime manufacturedAt;
    private Integer inspectionQty;
    private String heatLotNumber;
    // Key = SKU code (e.g. "TRB-BLD-01"), Value = exact serial numbers received for that line
    private Map<String, List<String>> serialNumbersBySku;
}
