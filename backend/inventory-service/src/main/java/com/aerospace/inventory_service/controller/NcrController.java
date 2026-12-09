package com.aerospace.inventory_service.controller;

import com.aerospace.common.audit.Audited;
import com.aerospace.inventory_service.common.ApiResponse;
import com.aerospace.inventory_service.dto.DispositionRequest;
import com.aerospace.inventory_service.dto.MrbDecisionRequest;
import com.aerospace.inventory_service.dto.NcrResponse;
import com.aerospace.inventory_service.security.CurrentUser;
import com.aerospace.inventory_service.service.NcrService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

// Non-Conformance Reports — auto-generated when QA rejects a batch
// (PartServiceImpl.processQADecision). A rejected batch stays blocked until its
// NCR is dispositioned here.
//
// AS9100 §8.7 — who signs is ALWAYS the logged-in user from the JWT:
//   1st signer (proposer)  : POST /{id}/disposition   QA_INSPECTOR / MANAGER / ADMIN
//   2nd signer (MRB)       : POST /{id}/mrb/approve   QA_INSPECTOR / PRODUCTION_ENGINEER / MANAGER / ADMIN
//                            POST /{id}/mrb/reject    (USE_AS_IS / REWORK only)
//   The two MRB signers must be different people, one QA and one Engineering/Manager —
//   NcrServiceImpl.requireQaPlusEngineering decides which side the 2nd signer must be from.
//   GET /{id}/verify-signature recomputes the stored SHA-256 signatures.
@RestController
@RequestMapping("/api/v1/inventory/ncr")
@RequiredArgsConstructor
public class NcrController {

    private final NcrService ncrService;

    @PreAuthorize("!hasRole('SUPPLIER')")
    @GetMapping
    public ResponseEntity<ApiResponse<List<NcrResponse>>> getAll(
            @RequestParam(required = false) String status) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", ncrService.getAll(status)));
    }

    @PreAuthorize("!hasRole('SUPPLIER')")
    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<NcrResponse>> getById(@PathVariable Long id) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", ncrService.getById(id)));
    }

    @Audited(action = "DISPOSITION", entityType = "NCR")
    @PreAuthorize("hasAnyRole('QA_INSPECTOR','MANAGER','ADMIN')")
    @PostMapping("/{id}/disposition")
    public ResponseEntity<ApiResponse<NcrResponse>> disposition(
            @PathVariable Long id, @RequestBody DispositionRequest request, Authentication authentication) {
        NcrResponse result = ncrService.disposition(id, request, CurrentUser.signer(authentication));
        String message = "PENDING_MRB_APPROVAL".equals(result.getStatus()) ? "PENDING_MRB_APPROVAL" : "DISPOSITIONED";
        return ResponseEntity.ok(new ApiResponse<>(message, result));
    }

    @Audited(action = "MRB_APPROVE", entityType = "NCR")
    @PreAuthorize("hasAnyRole('QA_INSPECTOR','PRODUCTION_ENGINEER','MANAGER','ADMIN')")
    @PostMapping("/{id}/mrb/approve")
    public ResponseEntity<ApiResponse<NcrResponse>> approveMrb(
            @PathVariable Long id, @RequestBody MrbDecisionRequest request, Authentication authentication) {
        return ResponseEntity.ok(new ApiResponse<>("DISPOSITIONED",
                ncrService.approveMrb(id, request, CurrentUser.signer(authentication))));
    }

    @Audited(action = "MRB_REJECT", entityType = "NCR")
    @PreAuthorize("hasAnyRole('QA_INSPECTOR','PRODUCTION_ENGINEER','MANAGER','ADMIN')")
    @PostMapping("/{id}/mrb/reject")
    public ResponseEntity<ApiResponse<NcrResponse>> rejectMrb(
            @PathVariable Long id, @RequestBody MrbDecisionRequest request, Authentication authentication) {
        return ResponseEntity.ok(new ApiResponse<>("MRB_REJECTED",
                ncrService.rejectMrb(id, request, CurrentUser.signer(authentication))));
    }

    @PreAuthorize("!hasRole('SUPPLIER')")
    @GetMapping("/{id}/verify-signature")
    public ResponseEntity<ApiResponse<NcrResponse>> verifySignature(@PathVariable Long id) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", ncrService.verifySignature(id)));
    }
}