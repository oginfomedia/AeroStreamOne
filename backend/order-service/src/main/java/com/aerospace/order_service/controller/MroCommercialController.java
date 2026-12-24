package com.aerospace.order_service.controller;

import com.aerospace.common.audit.Audited;
import com.aerospace.order_service.dto.ApiResponse;
import com.aerospace.order_service.dto.MroCommercialDTOs.*;
import com.aerospace.order_service.service.MroCommercialService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/work-orders/mro")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('PRODUCTION_ENGINEER','MAINTENANCE_ENGINEER','QA_INSPECTOR','PRODUCTION_SUPERVISOR','MANAGER','ADMIN')")
public class MroCommercialController {

    private final MroCommercialService commercialService;

    // ── Task Card Labour Clock-In / Clock-Out ────────────────────────────────

    @GetMapping("/labour")
    public ResponseEntity<ApiResponse<List<LabourLogResponse>>> listLabour(
            @RequestParam(required = false) Long taskCardId) {
        return ResponseEntity.ok(ApiResponse.success(commercialService.listLabourLogs(taskCardId)));
    }

    @PostMapping("/task-cards/{taskCardId}/clock-in")
    public ResponseEntity<ApiResponse<LabourLogResponse>> clockIn(
            @PathVariable Long taskCardId,
            @RequestBody(required = false) ClockInRequest req,
            Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Clocked in on task card",
                        commercialService.clockIn(taskCardId, req, auth.getName())));
    }

    @PostMapping("/labour/{logId}/clock-out")
    public ResponseEntity<ApiResponse<LabourLogResponse>> clockOut(
            @PathVariable Long logId,
            @RequestBody(required = false) ClockOutRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Clocked out & hours logged",
                commercialService.clockOut(logId, req)));
    }

    // ── FAA 8130-3 / EASA Form 1 Release Certificates ────────────────────────

    @GetMapping("/release-certificates")
    public ResponseEntity<ApiResponse<List<ReleaseCertResponse>>> listReleaseCerts() {
        return ResponseEntity.ok(ApiResponse.success(commercialService.listReleaseCertificates()));
    }

    @Audited(action = "ISSUE_RELEASE_CERT", entityType = "MroReleaseCertificate")
    @PostMapping("/release-certificates")
    public ResponseEntity<ApiResponse<ReleaseCertResponse>> issueReleaseCert(
            @Valid @RequestBody IssueReleaseCertRequest req, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Airworthiness Release Certificate issued",
                        commercialService.issueReleaseCertificate(req, auth.getName())));
    }

    @PostMapping("/release-certificates/{id}/revoke")
    public ResponseEntity<ApiResponse<ReleaseCertResponse>> revokeReleaseCert(
            @PathVariable Long id, @RequestParam(required = false) String reason) {
        return ResponseEntity.ok(ApiResponse.success("Release certificate revoked",
                commercialService.revokeReleaseCertificate(id, reason)));
    }

    // ── MRO Quotes (T&M, Flat Rate, NTE) ─────────────────────────────────────

    @GetMapping("/quotes")
    public ResponseEntity<ApiResponse<List<QuoteResponse>>> listQuotes() {
        return ResponseEntity.ok(ApiResponse.success(commercialService.listQuotes()));
    }

    @PostMapping("/quotes")
    public ResponseEntity<ApiResponse<QuoteResponse>> createQuote(
            @Valid @RequestBody CreateQuoteRequest req, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("MRO quote created", commercialService.createQuote(req, auth.getName())));
    }

    @PostMapping("/quotes/{id}/status")
    public ResponseEntity<ApiResponse<QuoteResponse>> updateQuoteStatus(
            @PathVariable Long id, @RequestParam String status, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Quote updated",
                commercialService.updateQuoteStatus(id, status, auth.getName())));
    }

    // ── Core Exchange, Repair & Return, Warranty Claims ──────────────────────

    @GetMapping("/service-orders")
    public ResponseEntity<ApiResponse<List<ServiceOrderResponse>>> listServiceOrders(
            @RequestParam(required = false) String category) {
        return ResponseEntity.ok(ApiResponse.success(commercialService.listServiceOrders(category)));
    }

    @PostMapping("/service-orders")
    public ResponseEntity<ApiResponse<ServiceOrderResponse>> createServiceOrder(
            @Valid @RequestBody CreateServiceOrderRequest req, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("MRO service order created",
                        commercialService.createServiceOrder(req, auth.getName())));
    }

    @PostMapping("/service-orders/{id}/status")
    public ResponseEntity<ApiResponse<ServiceOrderResponse>> updateServiceOrderStatus(
            @PathVariable Long id, @Valid @RequestBody UpdateServiceOrderStatusRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Service order updated",
                commercialService.updateServiceOrderStatus(id, req)));
    }
}
