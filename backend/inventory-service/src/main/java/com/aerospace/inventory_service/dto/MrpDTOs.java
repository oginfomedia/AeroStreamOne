package com.aerospace.inventory_service.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public class MrpDTOs {

    @Data
    public static class ForecastRequest {
        @NotNull(message = "Part is required")
        private Long partId;

        @NotNull(message = "Target period date is required")
        private LocalDate periodDate;

        @NotNull(message = "Forecast quantity is required")
        @Min(value = 1, message = "Forecast quantity must be at least 1")
        private Integer forecastQuantity;

        @Size(max = 1000)
        private String notes;
    }

    @Data
    @Builder
    public static class ForecastResponse {
        private Long id;
        private Long partId;
        private String skuCode;
        private String partName;
        private LocalDate periodDate;
        private Integer forecastQuantity;
        private String notes;
        private String status;
        private String createdBy;
        private LocalDateTime createdAt;
    }

    @Data
    public static class RunMrpRequest {
        private Integer horizonDays = 90;
        private Boolean includeDraftSalesOrders = false;
        private Boolean includeForecasts = true;
        private String bomType = "MBOM"; // MBOM | EBOM
    }

    @Data
    @Builder
    public static class MrpPlannedOrderResponse {
        private Long id;
        private String plannedOrderNumber;
        private Long partId;
        private String skuCode;
        private String partName;
        private String procurementType;
        private String actionType;
        private int bomLevel;
        private String parentSkuCode;
        private int grossRequirement;
        private int safetyStock;
        private int onHandStock;
        private int openPoSupply;
        private int openProductionSupply;
        private int netRequirement;
        private int leadTimeDays;
        private LocalDate requiredDate;
        private LocalDate suggestedReleaseDate;
        private boolean lateFlag;
        private String demandSources;
        private String status;
        private String convertedRef;
    }

    @Data
    @Builder
    public static class MrpRunResponse {
        private Long id;
        private String runNumber;
        private int horizonDays;
        private boolean includeDraftSalesOrders;
        private boolean includeForecasts;
        private String bomType;
        private int totalPartsEvaluated;
        private int totalShortages;
        private String warnings;
        private String executedBy;
        private LocalDateTime executedAt;
        private List<MrpPlannedOrderResponse> plannedOrders;
    }
}
