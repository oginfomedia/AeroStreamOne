package com.aerospace.procurement_service.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

// SCAR + supplier scorecard DTOs, grouped like RfqDTOs / RequisitionDTOs.
public class ScarDTOs {

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ScarResponse {
        private Long id;
        private String scarNumber;
        private Long supplierId;
        private String supplierName;
        private String poNumber;
        private String skuCode;
        private String batchNumber;
        private String ncrNumber;
        private Integer rejectedQuantity;
        private String status;
        private String issueSummary;
        private LocalDate dueDate;
        private boolean overdue;
        private String rootCause;
        private String correctiveAction;
        private String preventiveAction;
        private String respondedBy;
        private LocalDateTime respondedAt;
        private String verificationRemarks;
        private String closedBy;
        private LocalDateTime closedAt;
        private LocalDateTime createdAt;
    }

    @Data
    public static class ScarRespondRequest {
        @NotBlank(message = "Root cause is required")
        @Size(max = 2000)
        private String rootCause;
        @NotBlank(message = "Corrective action is required")
        @Size(max = 2000)
        private String correctiveAction;
        @Size(max = 2000)
        private String preventiveAction;
    }

    @Data
    public static class ScarVerifyRequest {
        // true → CLOSED; false → REJECTED (supplier must respond again). Required, so a
        // client can't close a SCAR just by omitting the field.
        @NotNull(message = "approved (true = close, false = reject) is required")
        private Boolean approved;
        @NotBlank(message = "Verification remarks are required")
        @Size(max = 1000)
        private String remarks;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SupplierScorecard {
        private Long supplierId;
        private String supplierName;
        private String vendorCode;
        private int totalPosEvaluated;
        private int onTimeDeliveries;
        private BigDecimal otdPercent;
        private long totalUnitsReceived;
        private long totalUnitsRejected;
        private int defectPpm;
        private long openScars;
        private String aslRiskLevel; // LOW, AT_RISK, SUSPENDED
        private boolean aslSuspended;
        private LocalDateTime updatedAt;
    }
}
