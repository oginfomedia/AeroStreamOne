package com.aerospace.reporting_service.controller;

import com.aerospace.reporting_service.client.dto.SalesReportSummaryDTO;
import com.aerospace.reporting_service.dto.*;
import com.aerospace.reporting_service.dto.AerospaceKpiDTOs.AerospaceKpiDashboardDTO;
import com.aerospace.reporting_service.service.AerospaceKpiService;
import com.aerospace.reporting_service.service.ReportService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@PreAuthorize("!hasRole('SUPPLIER')")
@RestController
@RequestMapping("/api/reports")
@RequiredArgsConstructor
public class ReportController {

    private final ReportService reportService;
    private final AerospaceKpiService aerospaceKpiService;

    @GetMapping("/dashboard/summary")
    public ResponseEntity<ApiResponse<DashboardSummaryDTO>> getDashboardSummary() {
        return ResponseEntity.ok(ApiResponse.success(reportService.getDashboardSummary()));
    }

    @GetMapping("/inventory/value")
    public ResponseEntity<ApiResponse<List<InventoryValueDTO>>> getInventoryValue() {
        return ResponseEntity.ok(ApiResponse.success(reportService.getInventoryValueByPart()));
    }

    @GetMapping("/qa/trends")
    public ResponseEntity<ApiResponse<List<QATrendDTO>>> getQATrends() {
        return ResponseEntity.ok(ApiResponse.success(reportService.getQATrends()));
    }

    @GetMapping("/production/yield")
    public ResponseEntity<ApiResponse<List<ProductionYieldDTO>>> getProductionYield() {
        return ResponseEntity.ok(ApiResponse.success(reportService.getProductionYield()));
    }

    @GetMapping("/work-orders/cycle-times")
    public ResponseEntity<ApiResponse<List<WorkOrderCycleDTO>>> getWorkOrderCycleTimes() {
        return ResponseEntity.ok(ApiResponse.success(reportService.getWorkOrderCycleTimes()));
    }

    @GetMapping("/sales/summary")
    public ResponseEntity<ApiResponse<SalesReportSummaryDTO>> getSalesSummary (@RequestParam(defaultValue = "30") int days) {
        return ResponseEntity.ok(ApiResponse.success(reportService.getSalesSummary(days)));
    }

    // MANAGER/ADMIN only: the dashboard is assembled by forwarding the caller's JWT to sales, finance,
    // production and resource endpoints that only these roles can read; other roles got silent zeros.
    @PreAuthorize("hasAnyRole('MANAGER','ADMIN')")
    @GetMapping("/aerospace-kpis")
    public ResponseEntity<ApiResponse<AerospaceKpiDashboardDTO>> getAerospaceKpis(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) String programCode,
            @RequestParam(required = false) String plant) {
        return ResponseEntity.ok(ApiResponse.success(
                aerospaceKpiService.getDashboard(fromDate, toDate, programCode, plant)));
    }
}