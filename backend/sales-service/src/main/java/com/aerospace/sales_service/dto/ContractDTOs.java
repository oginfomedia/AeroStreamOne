package com.aerospace.sales_service.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** DTOs for Aerospace Contracts, CLINs, Milestone Billing & Earned Value Management (EVM). */
public class ContractDTOs {

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CreateContractRequest {
        private String contractNumber;
        @NotBlank(message = "Program code is required")
        private String programCode;
        @NotBlank(message = "Contract title is required")
        private String title;
        @NotNull(message = "Customer ID is required")
        private Long customerId;
        @NotBlank(message = "Contract type is required")
        private String contractType; // FIXED_PRICE, TIME_AND_MATERIALS, COST_PLUS
        private String currency;
        private BigDecimal totalContractValue;
        private BigDecimal budgetAtCompletion;
        @NotNull(message = "Start date is required")
        private LocalDate startDate;
        @NotNull(message = "End date is required")
        private LocalDate endDate;
        private String status;
        private String notes;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AddClinRequest {
        @NotBlank(message = "CLIN number is required")
        private String clinNumber;
        @NotBlank(message = "Description is required")
        private String description;
        private String partNumber;
        private String clinType; // FFP, T_AND_M, CPFF, CPAF, NRE
        private Integer quantity;
        private BigDecimal unitPrice;
        private LocalDate plannedDueDate;
        private BigDecimal percentComplete;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UpdateClinProgressRequest {
        @NotNull(message = "percentComplete is required")
        private BigDecimal percentComplete;
        private String status;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AddMilestoneRequest {
        @NotBlank(message = "Milestone code is required")
        private String milestoneCode;
        @NotBlank(message = "Description is required")
        private String description;
        private BigDecimal billingPercent;
        private BigDecimal amount;
        private LocalDate dueDate;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class BillMilestoneRequest {
        private String invoiceRef;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RecordActualCostRequest {
        @NotNull(message = "Amount is required")
        private BigDecimal amount;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ClinResponse {
        private Long id;
        private String clinNumber;
        private String description;
        private String partNumber;
        private String clinType;
        private Integer quantity;
        private BigDecimal unitPrice;
        private BigDecimal totalValue;
        private LocalDate plannedDueDate;
        private BigDecimal percentComplete;
        private String status;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class MilestoneResponse {
        private Long id;
        private String milestoneCode;
        private String description;
        private BigDecimal billingPercent;
        private BigDecimal amount;
        private LocalDate dueDate;
        private String status;
        private String invoiceRef;
        private String billedBy;
        private LocalDateTime billedAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class EvmMetrics {
        private BigDecimal bac;                 // Budget at Completion
        private BigDecimal bcws;                // Planned Value (PV)
        private BigDecimal bcwp;                // Earned Value (EV)
        private BigDecimal acwp;                // Actual Cost (AC) = direct + production orders
        private BigDecimal directActualCost;
        private BigDecimal productionActualCost;
        private BigDecimal costVariance;        // CV = BCWP - ACWP
        private BigDecimal scheduleVariance;    // SV = BCWP - BCWS
        private BigDecimal cpi;                 // BCWP / ACWP
        private BigDecimal spi;                 // BCWP / BCWS
        private BigDecimal eac;                 // Estimate at Completion = BAC / CPI
        private BigDecimal etc;                 // Estimate to Complete = max(0, EAC - ACWP)
        private BigDecimal vac;                 // Variance at Completion = BAC - EAC
        private BigDecimal percentComplete;
        private BigDecimal billedAmount;
        private BigDecimal remainingBacklog;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ContractResponse {
        private Long id;
        private String contractNumber;
        private String programCode;
        private String title;
        private Long customerId;
        private String customerName;
        private String contractType;
        private String currency;
        private BigDecimal totalContractValue;
        private BigDecimal budgetAtCompletion;
        private BigDecimal actualCostIncurred;
        private LocalDate startDate;
        private LocalDate endDate;
        private String status;
        private String notes;
        private String createdBy;
        private LocalDateTime createdAt;
        private List<ClinResponse> clins;
        private List<MilestoneResponse> milestones;
        private EvmMetrics evm;
    }
}
