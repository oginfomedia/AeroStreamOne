package com.aerospace.order_service.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** Module 4 (Step 4B): Release Certificates (FAA 8130-3 / EASA Form 1), Labour Clock & MRO Commercial DTOs. */
public class MroCommercialDTOs {

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class ClockInRequest {
        private String mechanicLicenceNo;
        private BigDecimal hourlyRate;
        private String workNotes;
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class ClockOutRequest {
        private String workNotes;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class LabourLogResponse {
        private Long id;
        private Long taskCardId;
        private String cardNumber;
        private String tailNumber;
        private String mechanicUsername;
        private String mechanicLicenceNo;
        private LocalDateTime clockInAt;
        private LocalDateTime clockOutAt;
        private Integer minutesLogged;
        private BigDecimal hourlyRate;
        private BigDecimal labourCost;
        private String workNotes;
        private String status;
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class IssueReleaseCertRequest {
        @NotBlank(message = "formType (FAA_8130_3 or EASA_FORM_1) is required")
        private String formType;
        @NotNull(message = "aircraftId is required")
        private Long aircraftId;
        private Long workOrderId;
        private Long taskCardId;
        @NotBlank private String partDescription;
        @NotBlank private String partNumber;
        private String serialOrBatch;
        private Integer quantity;
        private String workStatus; // OVERHAULED, REPAIRED, INSPECTED, MODIFIED, NEW
        private String remarks;
        @NotBlank(message = "Certifying mechanic licence # is required")
        private String certifyingLicenceNo;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class ReleaseCertResponse {
        private Long id;
        private String certificateNumber;
        private String formType;
        private Long aircraftId;
        private String tailNumber;
        private String aircraftType;
        private Long workOrderId;
        private Long taskCardId;
        private String partDescription;
        private String partNumber;
        private String serialOrBatch;
        private Integer quantity;
        private String workStatus;
        private String remarks;
        private String certifyingLicenceNo;
        private String certifyingStaffName;
        private String certifyingAuthority;
        private String certifyingCategory;
        private String signatureHash;
        private LocalDateTime issuedAt;
        private String issuedBy;
        private String status;
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class CreateQuoteRequest {
        @NotNull private Long aircraftId;
        @NotBlank private String customerName;
        @NotBlank private String quoteType; // TIME_AND_MATERIALS, FLAT_RATE, NOT_TO_EXCEED
        private BigDecimal estimatedLabourHours;
        private BigDecimal labourRate;
        private BigDecimal estimatedMaterialCost;
        private BigDecimal flatRateAmount;
        private BigDecimal nteCapAmount;
        private String notes;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class QuoteResponse {
        private Long id;
        private String quoteNumber;
        private Long aircraftId;
        private String tailNumber;
        private String customerName;
        private String quoteType;
        private BigDecimal estimatedLabourHours;
        private BigDecimal labourRate;
        private BigDecimal estimatedMaterialCost;
        private BigDecimal flatRateAmount;
        private BigDecimal nteCapAmount;
        private BigDecimal quotedTotal;
        private BigDecimal actualLabourCost;
        private String status;
        private String approvedBy;
        private LocalDateTime approvedAt;
        private String notes;
        private String createdBy;
        private LocalDateTime createdAt;
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class CreateServiceOrderRequest {
        @NotBlank private String orderCategory; // CORE_EXCHANGE, REPAIR_AND_RETURN, WARRANTY_CLAIM
        private Long aircraftId;
        @NotBlank private String customerOrVendor;
        @NotBlank private String partNumber;
        @NotBlank private String partName;
        private String removedSerialNumber;
        private String replacementSerialNumber;
        private BigDecimal coreDepositAmount;
        private LocalDate coreDueDate;
        private BigDecimal claimAmount;
        private String defectSummary;
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class UpdateServiceOrderStatusRequest {
        @NotBlank private String status;
        private String resolutionNotes;
        private LocalDate coreReturnedAt;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class ServiceOrderResponse {
        private Long id;
        private String serviceNumber;
        private String orderCategory;
        private Long aircraftId;
        private String tailNumber;
        private String customerOrVendor;
        private String partNumber;
        private String partName;
        private String removedSerialNumber;
        private String replacementSerialNumber;
        private BigDecimal coreDepositAmount;
        private LocalDate coreDueDate;
        private LocalDate coreReturnedAt;
        private BigDecimal claimAmount;
        private String defectSummary;
        private String status;
        private String resolutionNotes;
        private String createdBy;
        private LocalDateTime createdAt;
    }
}
