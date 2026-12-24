package com.aerospace.reporting_service.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Module 7: Executive Aerospace KPI Dashboard DTOs. */
public class AerospaceKpiDTOs {

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class SupplierQualityTrendItem {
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
        private String aslRiskLevel;
        private boolean aslSuspended;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class MachineUtilItem {
        private Long machineId;
        private String machineCode;
        private String machineName;
        private String location;
        private String status;
        private String occupancy;
        private double utilizationPercent;
        private int scheduledMinutes;
        private int capacityMinutes;
        private boolean overdueMaintenance;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class SkillUtilItem {
        private String skillName;
        private int certifiedEmployees;
        private int busyEmployees;
        private double utilizationPercent;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class ProgramKpiItem {
        private String programCode;
        private String contractNumber;
        private int orderCount;
        private BigDecimal wipValue;
        private BigDecimal actualCost;
        private BigDecimal costVariance;
        private BigDecimal contractValue;
        private BigDecimal backlogValue;
        private BigDecimal cpi;
        private BigDecimal spi;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class AerospaceKpiDashboardDTO {
        // Applied filter echo + dynamic dropdown options
        private LocalDate fromDate;
        private LocalDate toDate;
        private String programFilter;
        private String plantFilter;
        /** All money KPIs are converted to this currency (organisation base currency). */
        private String reportingCurrency;
        /** Amounts left out because no exchange rate to the reporting currency exists. */
        private List<String> currencyWarnings;
        private List<String> availablePrograms;
        private List<String> availablePlants;

        // 1. Delivery & Order-to-Cash (OTIF, Book-to-Bill, Backlog)
        private double otifPercent;
        private long totalSalesOrders;
        private long openSalesOrders;
        private long backorderedOrders;
        private long dispatchedOrders;
        private BigDecimal bookingsValue;
        private BigDecimal billingsValue;
        private double bookToBillRatio;
        private BigDecimal backlogValue;

        // 2. Manufacturing & Quality (FPY, COPQ, MRO Turnaround)
        private double firstPassYieldPercent;
        private long totalProducedUnits;
        private long totalRejectedUnits;
        private BigDecimal scrapCost;
        private BigDecimal reworkEstimateCost;
        private BigDecimal costOfPoorQuality;
        private BigDecimal toolingAmortizationCost;
        private BigDecimal totalWipValue;
        private BigDecimal totalCostVariance;
        private long openNcrsCount;
        private long totalNcrsCount;
        private double mroTurnaroundDays;
        private long completedWorkOrdersCount;

        // 3. Supplier OTD & Defect PPM Trends
        private double avgSupplierOtdPercent;
        private double avgSupplierDefectPpm;
        private long atRiskSuppliersCount;
        private long suspendedSuppliersCount;
        private List<SupplierQualityTrendItem> supplierTrends;

        // 4. Machine & Skill Utilisation
        private double machineUtilizationPercent;
        private int totalMachinesCount;
        private int machinesBusyCount;
        private int machinesOverdueMaintCount;
        private List<MachineUtilItem> machineUtilisation;

        private double skillUtilizationPercent;
        private int activeEmployeesCount;
        private int busyEmployeesCount;
        private List<SkillUtilItem> skillUtilisation;

        // 5. Program Performance
        private List<ProgramKpiItem> programBreakdown;
    }
}
