package com.aerospace.inventory_service.controller;

import com.aerospace.common.audit.Audited;
import com.aerospace.inventory_service.common.ApiResponse;
import com.aerospace.inventory_service.dto.MrpDTOs.*;
import com.aerospace.inventory_service.service.MrpService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/inventory/mrp")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('PRODUCTION_ENGINEER','PROCUREMENT_OFFICER','MANAGER','ADMIN')")
public class MrpController {

    private final MrpService mrpService;

    @GetMapping("/forecasts")
    public ResponseEntity<ApiResponse<List<ForecastResponse>>> listForecasts() {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", mrpService.listForecasts()));
    }

    @Audited(action = "CREATE_FORECAST", entityType = "DemandForecast")
    @PostMapping("/forecasts")
    public ResponseEntity<ApiResponse<ForecastResponse>> createForecast(
            @Valid @RequestBody ForecastRequest request, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new ApiResponse<>("CREATED", mrpService.createForecast(request, auth.getName())));
    }

    @Audited(action = "CANCEL_FORECAST", entityType = "DemandForecast")
    @DeleteMapping("/forecasts/{id}")
    public ResponseEntity<ApiResponse<String>> cancelForecast(@PathVariable Long id) {
        mrpService.cancelForecast(id);
        return ResponseEntity.ok(new ApiResponse<>("CANCELLED", "Forecast cancelled"));
    }

    @Audited(action = "RUN_MRP", entityType = "MrpRun")
    @PostMapping("/run")
    public ResponseEntity<ApiResponse<MrpRunResponse>> runMrp(
            @RequestBody(required = false) RunMrpRequest request, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new ApiResponse<>("MRP_COMPLETED",
                        mrpService.runMrp(request != null ? request : new RunMrpRequest(), auth.getName())));
    }

    @GetMapping("/runs")
    public ResponseEntity<ApiResponse<List<MrpRunResponse>>> listRuns() {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", mrpService.listRuns()));
    }

    @GetMapping("/runs/{id}")
    public ResponseEntity<ApiResponse<MrpRunResponse>> getRun(@PathVariable Long id) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", mrpService.getRun(id)));
    }

    @Audited(action = "CONVERT_PLANNED_ORDER", entityType = "MrpPlannedOrder")
    @PostMapping("/planned-orders/{id}/convert")
    public ResponseEntity<ApiResponse<MrpPlannedOrderResponse>> convertPlannedOrder(@PathVariable Long id) {
        return ResponseEntity.ok(new ApiResponse<>("CONVERTED", mrpService.convertPlannedOrder(id)));
    }

    @Audited(action = "DISMISS_PLANNED_ORDER", entityType = "MrpPlannedOrder")
    @PostMapping("/planned-orders/{id}/dismiss")
    public ResponseEntity<ApiResponse<MrpPlannedOrderResponse>> dismissPlannedOrder(@PathVariable Long id) {
        return ResponseEntity.ok(new ApiResponse<>("DISMISSED", mrpService.dismissPlannedOrder(id)));
    }
}
