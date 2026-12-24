package com.aerospace.sales_service.controller;

import com.aerospace.sales_service.common.ApiResponse;
import com.aerospace.sales_service.dto.ContractDTOs.*;
import com.aerospace.sales_service.service.AerospaceContractService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/sales/contracts")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('SALES_EXECUTIVE','SALES_MANAGER','ACCOUNTANT','FINANCE_MANAGER','PRODUCTION_ENGINEER','MANAGER','ADMIN')")
public class AerospaceContractController {

    private final AerospaceContractService contractService;

    @GetMapping
    public ResponseEntity<ApiResponse<List<ContractResponse>>> list() {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", contractService.listContracts()));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<ContractResponse>> get(@PathVariable Long id) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", contractService.getContract(id)));
    }

    @PreAuthorize("hasAnyRole('SALES_MANAGER','FINANCE_MANAGER','MANAGER','ADMIN')")
    @PostMapping
    public ResponseEntity<ApiResponse<ContractResponse>> create(
            @Valid @RequestBody CreateContractRequest request, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new ApiResponse<>("CONTRACT_CREATED", contractService.createContract(request, auth.getName())));
    }

    @PreAuthorize("hasAnyRole('SALES_EXECUTIVE','SALES_MANAGER','FINANCE_MANAGER','MANAGER','ADMIN')")
    @PostMapping("/{id}/clins")
    public ResponseEntity<ApiResponse<ContractResponse>> addClin(
            @PathVariable Long id, @Valid @RequestBody AddClinRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new ApiResponse<>("CLIN_ADDED", contractService.addClin(id, request)));
    }

    @PreAuthorize("hasAnyRole('SALES_EXECUTIVE','SALES_MANAGER','PRODUCTION_ENGINEER','FINANCE_MANAGER','MANAGER','ADMIN')")
    @PatchMapping("/{id}/clins/{clinId}/progress")
    public ResponseEntity<ApiResponse<ContractResponse>> updateClinProgress(
            @PathVariable Long id, @PathVariable Long clinId,
            @Valid @RequestBody UpdateClinProgressRequest request) {
        return ResponseEntity.ok(new ApiResponse<>("CLIN_UPDATED",
                contractService.updateClinProgress(id, clinId, request)));
    }

    @PreAuthorize("hasAnyRole('SALES_EXECUTIVE','SALES_MANAGER','FINANCE_MANAGER','MANAGER','ADMIN')")
    @PostMapping("/{id}/milestones")
    public ResponseEntity<ApiResponse<ContractResponse>> addMilestone(
            @PathVariable Long id, @Valid @RequestBody AddMilestoneRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new ApiResponse<>("MILESTONE_ADDED", contractService.addMilestone(id, request)));
    }

    @PreAuthorize("hasAnyRole('SALES_MANAGER','ACCOUNTANT','FINANCE_MANAGER','MANAGER','ADMIN')")
    @PostMapping("/{id}/milestones/{milestoneId}/ready")
    public ResponseEntity<ApiResponse<ContractResponse>> markReady(
            @PathVariable Long id, @PathVariable Long milestoneId) {
        return ResponseEntity.ok(new ApiResponse<>("MILESTONE_READY",
                contractService.markMilestoneReady(id, milestoneId)));
    }

    @PreAuthorize("hasAnyRole('SALES_MANAGER','ACCOUNTANT','FINANCE_MANAGER','MANAGER','ADMIN')")
    @PostMapping("/{id}/milestones/{milestoneId}/bill")
    public ResponseEntity<ApiResponse<ContractResponse>> billMilestone(
            @PathVariable Long id, @PathVariable Long milestoneId,
            @RequestBody(required = false) BillMilestoneRequest request,
            Authentication auth) {
        return ResponseEntity.ok(new ApiResponse<>("MILESTONE_BILLED",
                contractService.billMilestone(id, milestoneId, request, auth.getName())));
    }

    @PreAuthorize("hasAnyRole('ACCOUNTANT','FINANCE_MANAGER','MANAGER','ADMIN')")
    @PostMapping("/{id}/actual-cost")
    public ResponseEntity<ApiResponse<ContractResponse>> recordActualCost(
            @PathVariable Long id, @Valid @RequestBody RecordActualCostRequest request) {
        return ResponseEntity.ok(new ApiResponse<>("ACTUAL_COST_RECORDED",
                contractService.recordActualCost(id, request)));
    }
}
