package com.aerospace.qa_service.controller;

import com.aerospace.common.audit.Audited;
import com.aerospace.qa_service.common.ApiResponse;
import com.aerospace.qa_service.dto.FaiCreateRequestDTO;
import com.aerospace.qa_service.dto.FaiPerformRequestDTO;
import com.aerospace.qa_service.dto.FaiResponseDTO;
import com.aerospace.qa_service.service.FaiService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/qa/fai")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('QA_INSPECTOR','MANAGER','ADMIN')")
public class FaiController {

    private final FaiService faiService;

    @Audited(action = "CREATE", entityType = "Fai")
    // Opening a PENDING FAI is not a sign-off (performFai stays QA-only). Production engineers
    // need it because an ECO cut-over they execute opens the Delta FAI under their login.
    @PreAuthorize("hasAnyRole('QA_INSPECTOR','PRODUCTION_ENGINEER','MANAGER','ADMIN')")
    @PostMapping
    public ResponseEntity<ApiResponse<FaiResponseDTO>> createManual(@Valid @RequestBody FaiCreateRequestDTO dto) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new ApiResponse<>("FAI_CREATED", faiService.createManual(dto)));
    }

    @GetMapping("/pending")
    public ResponseEntity<ApiResponse<List<FaiResponseDTO>>> getPending() {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", faiService.getPendingQueue()));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<FaiResponseDTO>> getById(@PathVariable Long id) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", faiService.getById(id)));
    }

    @PreAuthorize("hasAnyRole('QA_INSPECTOR','WAREHOUSE_OPERATOR','SALES_MANAGER','MANAGER','ADMIN')")
    @GetMapping("/part/{partId}/history")
    public ResponseEntity<ApiResponse<List<FaiResponseDTO>>> getByPart(@PathVariable Long partId) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", faiService.getByPartId(partId)));
    }

    @Audited(action = "COMPLETE", entityType = "Fai")
    @PostMapping("/{id}/perform")
    public ResponseEntity<ApiResponse<FaiResponseDTO>> perform(
            @PathVariable Long id, @Valid @RequestBody FaiPerformRequestDTO dto,
            Authentication authentication) {
        // The signer is whoever is logged in; anything the browser sent is discarded.
        // Same pattern as QAController.submitDecision (lines 37-44).
        dto.setInspectorUsername(null);
        dto.setInspectorName(null);
        if (authentication != null && authentication.getName() != null) {
            String fullName = authentication.getDetails() instanceof String s && !s.isBlank() ? s : null;
            dto.setInspectorUsername(authentication.getName());
            dto.setInspectorName(fullName != null ? fullName : authentication.getName());
        }
        return ResponseEntity.ok(new ApiResponse<>("FAI_COMPLETED", faiService.performFai(id, dto)));
    }

    @GetMapping("/{id}/verify-signature")
    public ResponseEntity<ApiResponse<FaiResponseDTO>> verifySignature(@PathVariable Long id) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", faiService.verifySignature(id)));
    }
}
