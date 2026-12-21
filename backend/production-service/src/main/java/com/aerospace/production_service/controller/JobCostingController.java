package com.aerospace.production_service.controller;

import com.aerospace.production_service.common.ApiResponse;
import com.aerospace.production_service.dto.JobCostingDTOs.ContractActualCostDTO;
import com.aerospace.production_service.dto.JobCostingDTOs.CostingSummaryDTO;
import com.aerospace.production_service.dto.JobCostingDTOs.OrderCostBreakdownDTO;
import com.aerospace.production_service.dto.JobCostingDTOs.UpdateOrderCostConfigRequest;
import com.aerospace.production_service.service.JobCostingService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/production/costing")
@RequiredArgsConstructor
public class JobCostingController {

    private final JobCostingService jobCostingService;

    @PreAuthorize("hasAnyRole('PRODUCTION_ENGINEER','ACCOUNTANT','FINANCE_MANAGER','SALES_EXECUTIVE','SALES_MANAGER','MANAGER','ADMIN')")
    @GetMapping("/summary")
    public ResponseEntity<ApiResponse<CostingSummaryDTO>> getSummary() {
        return ResponseEntity.ok(ApiResponse.success(jobCostingService.getCostingSummary()));
    }

    @PreAuthorize("hasAnyRole('PRODUCTION_ENGINEER','ACCOUNTANT','FINANCE_MANAGER','MANAGER','ADMIN')")
    @GetMapping("/orders/{orderId}")
    public ResponseEntity<ApiResponse<OrderCostBreakdownDTO>> getOrderCosting(@PathVariable Long orderId) {
        return ResponseEntity.ok(ApiResponse.success(jobCostingService.getOrderCosting(orderId)));
    }

    @PreAuthorize("hasAnyRole('PRODUCTION_ENGINEER','ACCOUNTANT','FINANCE_MANAGER','MANAGER','ADMIN')")
    @PatchMapping("/orders/{orderId}")
    public ResponseEntity<ApiResponse<OrderCostBreakdownDTO>> updateOrderCostConfig(
            @PathVariable Long orderId,
            @RequestBody UpdateOrderCostConfigRequest request) {
        return ResponseEntity.ok(ApiResponse.success(jobCostingService.updateOrderCostConfig(orderId, request)));
    }

    @PreAuthorize("hasAnyRole('PRODUCTION_ENGINEER','ACCOUNTANT','FINANCE_MANAGER','SALES_EXECUTIVE','SALES_MANAGER','MANAGER','ADMIN')")
    @GetMapping("/by-contract/{contractNumber}")
    public ResponseEntity<ApiResponse<ContractActualCostDTO>> getByContract(@PathVariable String contractNumber) {
        return ResponseEntity.ok(ApiResponse.success(jobCostingService.getContractActualCost(contractNumber)));
    }
}
