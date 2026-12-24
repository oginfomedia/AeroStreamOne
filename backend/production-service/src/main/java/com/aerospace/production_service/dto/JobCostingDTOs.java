package com.aerospace.production_service.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

/** DTOs for Job & Program Costing, WIP Valuation and Tooling Amortisation. */
public class JobCostingDTOs {

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OrderCostBreakdownDTO {
        private Long orderId;
        private String poNumber;
        private String productName;
        private String productCode;
        private String status;
        private Integer plannedQuantity;
        private Integer producedQuantity;
        private Integer rejectedQuantity;

        private String programCode;
        private String contractNumber;
        private BigDecimal standardLabourRate;
        private BigDecimal standardOverheadRate;

        private BigDecimal standardMaterialCost;
        private BigDecimal actualMaterialCost;
        private BigDecimal scrapCost;

        private Integer plannedMinutes;
        private Integer actualMinutes;

        private BigDecimal standardLabourCost;
        private BigDecimal actualLabourCost;

        private BigDecimal standardOverheadCost;
        private BigDecimal actualOverheadCost;

        private BigDecimal toolingAmortizationCost;   // actual tool wear
        private BigDecimal standardToolingCost;       // planned tool wear (routing tool × planned qty)

        private BigDecimal totalStandardCost;
        private BigDecimal totalActualCost;
        private BigDecimal costVariance;       // actual - standard (+ = over-budget, - = favourable)
        private BigDecimal wipValuation;       // totalActualCost while open, 0 once COMPLETED/CANCELLED
        private BigDecimal unitActualCost;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CostingSummaryDTO {
        private BigDecimal totalWipValue;
        private BigDecimal totalStandardCost;
        private BigDecimal totalActualCost;
        private BigDecimal totalVariance;
        private BigDecimal totalScrapCost;
        private BigDecimal totalToolingAmortization;
        private Integer activeWipOrderCount;
        private List<OrderCostBreakdownDTO> orders;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UpdateOrderCostConfigRequest {
        private String programCode;
        private String contractNumber;
        private BigDecimal standardLabourRate;
        private BigDecimal standardOverheadRate;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ContractActualCostDTO {
        private String contractNumber;
        private Integer orderCount;
        private BigDecimal totalActualCost;
        private BigDecimal totalWipValue;
    }
}
