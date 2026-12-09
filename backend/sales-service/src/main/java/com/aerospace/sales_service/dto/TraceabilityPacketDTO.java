package com.aerospace.sales_service.dto;

import com.aerospace.sales_service.client.dto.QaCocInfo;
import com.aerospace.sales_service.client.dto.QaFaiInfo;
import com.aerospace.sales_service.entity.DispatchStatus;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

// Customer-facing traceability packet for one dispatch: every shipped batch with its
// source PO, Certificate of Conformance and AS9102 First Article Inspection.
@Data
@Builder
public class TraceabilityPacketDTO {
    private Long dispatchId;
    private String dispatchNumber;
    private DispatchStatus dispatchStatus;
    private String orderNumber;
    private String customerName;
    private String carrierName;
    private String trackingNumber;
    private String packedBy;
    private LocalDateTime packedAt;
    private String dispatchedBy;
    private LocalDateTime dispatchedAt;
    private LocalDateTime generatedAt;
    private List<TraceabilityBatchItem> items;

    @Data
    @Builder
    public static class TraceabilityBatchItem {
        private Long partId;
        private String partNumber;
        private String partName;
        private String batchNumber;
        private Integer quantity;
        private String sourcePoNumber;
        private LocalDateTime expiryDate;
        private QaCocInfo coc;
        private QaFaiInfo fai;
    }
}
