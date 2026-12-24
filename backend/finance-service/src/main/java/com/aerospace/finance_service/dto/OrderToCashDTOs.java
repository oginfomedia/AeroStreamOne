package com.aerospace.finance_service.dto;

import com.aerospace.finance_service.entity.SupplierPayment.PaymentMethod;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** DTOs for Order-to-Cash: Customer Invoices, Cash Receipts, Credit Memos & Open-Item AR/AP Clearing. */
public class OrderToCashDTOs {

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class CustomerInvoiceLineRequest {
        @NotBlank(message = "Line description is required")
        private String description;
        private String partNumber;
        @Min(value = 1, message = "Quantity must be at least 1")
        private Integer quantity;
        @DecimalMin(value = "0.0", inclusive = true, message = "Unit price cannot be negative")
        private BigDecimal unitPrice;
        @DecimalMin(value = "0.0", inclusive = true, message = "Tax percent cannot be negative")
        private BigDecimal taxPercent;
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class CreateCustomerInvoiceRequest {
        @NotNull(message = "Customer ID is required")
        private Long customerId;
        private String salesOrderNumber;
        private String dispatchNumber;
        private String contractNumber;
        private LocalDate invoiceDate;
        private LocalDate dueDate;
        private String currency;
        private String remarks;
        private Long costCenterId;
        private Long profitCenterId;
        @Valid
        private List<CustomerInvoiceLineRequest> lines;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class CustomerInvoiceLineDTO {
        private Long id;
        private String description;
        private String partNumber;
        private Integer quantity;
        private BigDecimal unitPrice;
        private BigDecimal taxPercent;
        private BigDecimal lineTotal;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class CustomerInvoiceDTO {
        private Long id;
        private String invoiceNumber;
        private Long customerId;
        private String customerName;
        private String salesOrderNumber;
        private String dispatchNumber;
        private String contractNumber;
        private LocalDate invoiceDate;
        private LocalDate dueDate;
        private String currency;
        private BigDecimal subtotalAmount;
        private BigDecimal taxAmount;
        private BigDecimal totalAmount;
        private BigDecimal paidAmount;
        private BigDecimal openBalance;
        private String status;
        private String journalEntryRef;
        private String remarks;
        private String createdBy;
        private LocalDateTime createdAt;
        private List<CustomerInvoiceLineDTO> lines;
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class CreateCashReceiptRequest {
        @NotNull(message = "Customer ID is required")
        private Long customerId;
        private String invoiceNumber; // optional: auto-clears against this invoice if supplied
        private LocalDate receiptDate;
        @NotNull @Positive(message = "Receipt amount must be positive")
        private BigDecimal amount;
        private String currency;
        @NotNull(message = "Payment method is required")
        private PaymentMethod paymentMethod;
        private String referenceNo;
        private String remarks;
        private Long costCenterId;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class CashReceiptDTO {
        private Long id;
        private String receiptNumber;
        private Long customerId;
        private String customerName;
        private String invoiceNumber;
        private LocalDate receiptDate;
        private BigDecimal amount;
        private BigDecimal unallocatedAmount;
        private String currency;
        private PaymentMethod paymentMethod;
        private String referenceNo;
        private String status;
        private String journalEntryRef;
        private String remarks;
        private String createdBy;
        private LocalDateTime createdAt;
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class CreateCreditMemoRequest {
        @NotNull(message = "Customer ID is required")
        private Long customerId;
        private String invoiceNumber; // optional: auto-applies against this invoice if supplied
        private String rmaNumber;
        private String orderNumber;
        private LocalDate memoDate;
        @NotNull @Positive(message = "Credit amount must be positive")
        private BigDecimal amount;
        private String currency;
        private String reason;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class CustomerCreditMemoDTO {
        private Long id;
        private String creditMemoNumber;
        private Long customerId;
        private String customerName;
        private String invoiceNumber;
        private String rmaNumber;
        private String orderNumber;
        private LocalDate memoDate;
        private BigDecimal amount;
        private BigDecimal remainingAmount;
        private String currency;
        private String reason;
        private String status;
        private String journalEntryRef;
        private String createdBy;
        private LocalDateTime createdAt;
    }

    @Data @NoArgsConstructor @AllArgsConstructor
    public static class ClearOpenItemRequest {
        @NotBlank(message = "ledgerType (AR or AP) is required")
        private String ledgerType;
        @NotBlank(message = "invoiceRef is required")
        private String invoiceRef;
        @NotBlank(message = "settlementRef is required")
        private String settlementRef;
        @NotBlank(message = "settlementType is required")
        private String settlementType; // CASH_RECEIPT, CREDIT_MEMO, SUPPLIER_PAYMENT, DEBIT_NOTE
        @NotNull @Positive(message = "amount must be positive")
        private BigDecimal amount;
        private String remarks;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class OpenClearingRecordDTO {
        private Long id;
        private String clearingNumber;
        private String ledgerType;
        private String counterpartyRef;
        private String counterpartyName;
        private String invoiceRef;
        private String settlementRef;
        private String settlementType;
        private BigDecimal clearedAmount;
        private String currency;
        private LocalDate clearedDate;
        private String remarks;
        private String clearedBy;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class OpenDocumentItemDTO {
        private String documentRef;
        private String documentType;   // CUSTOMER_INVOICE, CASH_RECEIPT, CREDIT_MEMO, VENDOR_INVOICE, SUPPLIER_PAYMENT, DEBIT_NOTE
        private String counterpartyRef;
        private String counterpartyName;
        private LocalDate documentDate;
        private LocalDate dueDate;
        private String currency;
        private BigDecimal originalAmount;
        private BigDecimal clearedAmount;
        private BigDecimal openAmount;
        private String status;         // OPEN, PARTIAL, CLEARED
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class OpenItemClearingSummaryDTO {
        private BigDecimal totalArOpenInvoices;
        private BigDecimal totalArUnappliedCredits;
        private BigDecimal totalApOpenPayables;
        private BigDecimal totalApUnappliedPayments;
        private List<OpenDocumentItemDTO> arOpenInvoices;
        private List<OpenDocumentItemDTO> arAvailableSettlements;
        private List<OpenDocumentItemDTO> apOpenInvoices;
        private List<OpenDocumentItemDTO> apAvailableSettlements;
        private List<OpenClearingRecordDTO> clearingHistory;
    }
}
