package com.aerospace.inventory_service.controller;

import com.aerospace.common.audit.Audited;
import com.aerospace.inventory_service.common.ApiResponse;
import com.aerospace.inventory_service.dto.*;
import com.aerospace.inventory_service.security.CurrentUser;
import com.aerospace.inventory_service.service.QualityAuditService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/inventory/audits")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('QA_INSPECTOR','MANAGER','ADMIN')")
public class QualityAuditController {

    private final QualityAuditService auditService;

    @Audited(action = "CREATE", entityType = "QualityAudit")
    @PostMapping
    public ResponseEntity<ApiResponse<QualityAuditResponseDTO>> createAudit(
            @Valid @RequestBody QualityAuditRequestDTO dto, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new ApiResponse<>("AUDIT_SCHEDULED", auditService.createAudit(dto, CurrentUser.displayName(auth))));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<QualityAuditResponseDTO>>> listAudits(
            @RequestParam(required = false) String auditType,
            @RequestParam(required = false) String status) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", auditService.listAudits(auditType, status)));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<QualityAuditResponseDTO>> getAudit(@PathVariable Long id) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", auditService.getAudit(id)));
    }

    @Audited(action = "UPDATE_STATUS", entityType = "QualityAudit")
    @PostMapping("/{id}/status")
    public ResponseEntity<ApiResponse<QualityAuditResponseDTO>> updateStatus(
            @PathVariable Long id, @RequestBody(required = false) Map<String, String> body) {
        String status = body != null ? body.get("status") : null;
        String summaryNotes = body != null ? body.get("summaryNotes") : null;
        return ResponseEntity.ok(new ApiResponse<>("AUDIT_UPDATED",
                auditService.updateAuditStatus(id, status, summaryNotes)));
    }

    @Audited(action = "ADD_FINDING", entityType = "QualityAuditFinding")
    @PostMapping("/{id}/findings")
    public ResponseEntity<ApiResponse<AuditFindingResponseDTO>> addFinding(
            @PathVariable Long id, @Valid @RequestBody AuditFindingRequestDTO dto) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new ApiResponse<>("FINDING_ADDED", auditService.addFinding(id, dto)));
    }

    @Audited(action = "RAISE_CAPA", entityType = "QualityAuditFinding")
    @PostMapping("/findings/{findingId}/raise-capa")
    public ResponseEntity<ApiResponse<AuditFindingResponseDTO>> raiseCapa(
            @PathVariable Long findingId,
            @RequestBody(required = false) CapaOpenRequest request,
            Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new ApiResponse<>("CAPA_RAISED",
                        auditService.raiseCapaFromFinding(findingId, request, CurrentUser.displayName(auth))));
    }

    @Audited(action = "VERIFY_CLOSE", entityType = "QualityAuditFinding")
    @PostMapping("/findings/{findingId}/verify-close")
    public ResponseEntity<ApiResponse<AuditFindingResponseDTO>> verifyClose(
            @PathVariable Long findingId,
            @RequestBody(required = false) Map<String, String> body,
            Authentication auth) {
        String notes = body != null ? body.get("verificationNotes") : null;
        return ResponseEntity.ok(new ApiResponse<>("FINDING_CLOSED",
                auditService.verifyCloseFinding(findingId, notes, CurrentUser.displayName(auth))));
    }
}
