package com.aerospace.procurement_service.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public class SupplierPortalDTOs {

    @Data
    public static class AcknowledgePoRequest {
        private LocalDate promisedDeliveryDate;
        @Size(max = 1000)
        private String notes;
    }

    @Data
    public static class CreateAsnLineRequest {
        @NotBlank(message = "SKU code is required")
        private String skuCode;

        @NotNull(message = "Shipped quantity is required")
        @Min(value = 1, message = "Shipped quantity must be at least 1")
        private Integer shippedQuantity;

        @Size(max = 100)
        private String batchNumber;

        @Size(max = 2000)
        private String serialNumbers;

        @Size(max = 100)
        private String heatLotNumber;

        private LocalDate expiryDate;
    }

    @Data
    public static class CreateAsnRequest {
        private LocalDate shipDate;
        private LocalDate expectedArrivalDate;
        @Size(max = 120)
        private String carrier;
        @Size(max = 120)
        private String trackingNumber;
        @Size(max = 120)
        private String packingSlipNumber;
        @Size(max = 1000)
        private String notes;

        @NotEmpty(message = "ASN must have at least one line item")
        @Valid
        private List<CreateAsnLineRequest> lines;
    }

    @Data
    @Builder
    public static class AsnLineResponse {
        private Long id;
        private String skuCode;
        private Integer shippedQuantity;
        private String batchNumber;
        private String serialNumbers;
        private String heatLotNumber;
        private LocalDate expiryDate;
    }

    @Data
    @Builder
    public static class AsnResponse {
        private Long id;
        private String asnNumber;
        private Long purchaseOrderId;
        private String poNumber;
        private Long supplierId;
        private LocalDate shipDate;
        private LocalDate expectedArrivalDate;
        private String carrier;
        private String trackingNumber;
        private String packingSlipNumber;
        private String status;
        private String notes;
        private String submittedBy;
        private LocalDateTime createdAt;
        private List<AsnLineResponse> lines;
    }

    @Data
    @Builder
    public static class PoDocumentResponse {
        private Long id;
        private String docNumber;
        private Long purchaseOrderId;
        private String poNumber;
        private Long asnId;
        private Long supplierId;
        private String docType;
        private String title;
        private String fileName;
        private String contentType;
        private Long fileSizeBytes;
        private String sha256Checksum;
        private String uploadedBy;
        private LocalDateTime createdAt;
    }
}
