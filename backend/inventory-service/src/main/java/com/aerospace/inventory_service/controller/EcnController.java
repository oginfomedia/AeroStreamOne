package com.aerospace.inventory_service.controller;

import com.aerospace.common.audit.Audited;
import com.aerospace.inventory_service.common.ApiResponse;
import com.aerospace.inventory_service.dto.EcnApprovalRequestDTO;
import com.aerospace.inventory_service.dto.EcnCreateRequestDTO;
import com.aerospace.inventory_service.dto.EcnResponseDTO;
import com.aerospace.inventory_service.security.CurrentUser;
import com.aerospace.inventory_service.service.EcnService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/inventory/ecn")
@RequiredArgsConstructor
public class EcnController {

    private final EcnService ecnService;

    @Audited(action = "CREATE", entityType = "EngineeringChangeOrder")
    @PreAuthorize("hasAnyRole('PRODUCTION_ENGINEER','QA_INSPECTOR','MANAGER','ADMIN')")
    @PostMapping
    public ResponseEntity<ApiResponse<EcnResponseDTO>> create(
            @Valid @RequestBody EcnCreateRequestDTO request, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new ApiResponse<>("ECO_CREATED", ecnService.createEco(request, CurrentUser.signer(auth))));
    }

    @PreAuthorize("!hasRole('SUPPLIER')")
    @GetMapping
    public ResponseEntity<ApiResponse<List<EcnResponseDTO>>> listAll() {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", ecnService.listAll()));
    }

    @PreAuthorize("!hasRole('SUPPLIER')")
    @GetMapping("/part/{partId}")
    public ResponseEntity<ApiResponse<List<EcnResponseDTO>>> listByPart(@PathVariable Long partId) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", ecnService.listByPart(partId)));
    }

    @Audited(action = "IMPACT_ANALYSIS", entityType = "EngineeringChangeOrder")
    @PreAuthorize("hasAnyRole('PRODUCTION_ENGINEER','QA_INSPECTOR','MANAGER','ADMIN')")
    @PostMapping("/{id}/analyze-impact")
    public ResponseEntity<ApiResponse<EcnResponseDTO>> analyzeImpact(@PathVariable Long id) {
        return ResponseEntity.ok(new ApiResponse<>("IMPACT_ANALYZED", ecnService.analyzeImpact(id)));
    }

    @Audited(action = "SUBMIT", entityType = "EngineeringChangeOrder")
    @PreAuthorize("hasAnyRole('PRODUCTION_ENGINEER','QA_INSPECTOR','MANAGER','ADMIN')")
    @PostMapping("/{id}/submit")
    public ResponseEntity<ApiResponse<EcnResponseDTO>> submit(@PathVariable Long id, Authentication auth) {
        return ResponseEntity.ok(new ApiResponse<>("SUBMITTED", ecnService.submitForApproval(id, CurrentUser.signer(auth))));
    }

    @Audited(action = "APPROVE_ENG", entityType = "EngineeringChangeOrder")
    @PreAuthorize("hasAnyRole('PRODUCTION_ENGINEER','MANAGER','ADMIN')")
    @PostMapping("/{id}/approve-engineering")
    public ResponseEntity<ApiResponse<EcnResponseDTO>> approveEngineering(
            @PathVariable Long id, @RequestBody(required = false) EcnApprovalRequestDTO req, Authentication auth) {
        return ResponseEntity.ok(new ApiResponse<>("ENG_APPROVED",
                ecnService.approveEngineering(id, req, CurrentUser.signer(auth))));
    }

    @Audited(action = "APPROVE_QA", entityType = "EngineeringChangeOrder")
    @PreAuthorize("hasAnyRole('QA_INSPECTOR','MANAGER','ADMIN')")
    @PostMapping("/{id}/approve-qa")
    public ResponseEntity<ApiResponse<EcnResponseDTO>> approveQa(
            @PathVariable Long id, @RequestBody(required = false) EcnApprovalRequestDTO req, Authentication auth) {
        return ResponseEntity.ok(new ApiResponse<>("QA_APPROVED",
                ecnService.approveQa(id, req, CurrentUser.signer(auth))));
    }

    @Audited(action = "APPROVE_MRB", entityType = "EngineeringChangeOrder")
    @PreAuthorize("hasAnyRole('MANAGER','ADMIN')")
    @PostMapping("/{id}/approve-mrb")
    public ResponseEntity<ApiResponse<EcnResponseDTO>> approveMrb(
            @PathVariable Long id, @RequestBody(required = false) EcnApprovalRequestDTO req, Authentication auth) {
        return ResponseEntity.ok(new ApiResponse<>("MRB_APPROVED",
                ecnService.approveCustomerMrb(id, req, CurrentUser.signer(auth))));
    }

    @Audited(action = "REJECT", entityType = "EngineeringChangeOrder")
    @PreAuthorize("hasAnyRole('PRODUCTION_ENGINEER','QA_INSPECTOR','MANAGER','ADMIN')")
    @PostMapping("/{id}/reject")
    public ResponseEntity<ApiResponse<EcnResponseDTO>> reject(
            @PathVariable Long id, @RequestBody(required = false) EcnApprovalRequestDTO req, Authentication auth) {
        return ResponseEntity.ok(new ApiResponse<>("REJECTED", ecnService.reject(id, req, CurrentUser.signer(auth))));
    }

    // Withdraw an ECO that will not be implemented (originator, or MANAGER / ADMIN — checked in the service).
    @Audited(action = "CANCEL", entityType = "EngineeringChangeOrder")
    @PreAuthorize("hasAnyRole('PRODUCTION_ENGINEER','QA_INSPECTOR','MANAGER','ADMIN')")
    @PostMapping("/{id}/cancel")
    public ResponseEntity<ApiResponse<EcnResponseDTO>> cancel(
            @PathVariable Long id, @RequestBody(required = false) EcnApprovalRequestDTO req, Authentication auth) {
        return ResponseEntity.ok(new ApiResponse<>("CANCELLED", ecnService.cancel(id, req, CurrentUser.signer(auth))));
    }

    @Audited(action = "CUTOVER", entityType = "EngineeringChangeOrder")
    @PreAuthorize("hasAnyRole('PRODUCTION_ENGINEER','MANAGER','ADMIN')")
    @PostMapping("/{id}/cutover")
    public ResponseEntity<ApiResponse<EcnResponseDTO>> cutOver(@PathVariable Long id, Authentication auth) {
        return ResponseEntity.ok(new ApiResponse<>("IMPLEMENTED", ecnService.cutOver(id, CurrentUser.signer(auth))));
    }
}