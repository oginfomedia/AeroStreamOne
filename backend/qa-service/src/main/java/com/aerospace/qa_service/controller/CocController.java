package com.aerospace.qa_service.controller;

import com.aerospace.common.audit.Audited;
import com.aerospace.qa_service.common.ApiResponse;
import com.aerospace.qa_service.dto.CocGenerateRequest;
import com.aerospace.qa_service.dto.CocResponse;
import com.aerospace.qa_service.service.CocService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/qa/coc")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('QA_INSPECTOR','MANAGER','ADMIN')")
public class CocController {

    private final CocService cocService;

    @Audited(action = "CREATE", entityType = "Coc")
    @PostMapping
    public ResponseEntity<ApiResponse<CocResponse>> generate(@Valid @RequestBody CocGenerateRequest request,
                                                             Authentication authentication) {
        // The issuer is whoever is logged in; anything the browser sent is discarded.
        // Same pattern as QAController.submitDecision and FaiController.perform.
        request.setIssuedBy(null);
        request.setIssuedByUsername(null);
        if (authentication != null && authentication.getName() != null) {
            String fullName = authentication.getDetails() instanceof String s && !s.isBlank() ? s : null;
            request.setIssuedByUsername(authentication.getName());
            request.setIssuedBy(fullName != null ? fullName : authentication.getName());
        }
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new ApiResponse<>("COC_ISSUED", cocService.generate(request)));
    }

    @GetMapping("/{id}/verify-signature")
    public ResponseEntity<ApiResponse<CocResponse>> verifySignature(@PathVariable Long id) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", cocService.verifySignature(id)));
    }

    @PreAuthorize("hasAnyRole('QA_INSPECTOR','WAREHOUSE_OPERATOR','SALES_MANAGER','MANAGER','ADMIN')")
    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<CocResponse>> getById(@PathVariable Long id) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", cocService.getById(id)));
    }

    @PreAuthorize("hasAnyRole('QA_INSPECTOR','WAREHOUSE_OPERATOR','SALES_MANAGER','MANAGER','ADMIN')")
    @GetMapping("/batch/{batchNumber}")
    public ResponseEntity<ApiResponse<List<CocResponse>>> getByBatch(@PathVariable String batchNumber) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", cocService.getByBatch(batchNumber)));
    }

    @PreAuthorize("hasAnyRole('QA_INSPECTOR','WAREHOUSE_OPERATOR','SALES_MANAGER','MANAGER','ADMIN')")
    @GetMapping("/part/{partId}")
    public ResponseEntity<ApiResponse<List<CocResponse>>> getByPart(@PathVariable Long partId) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", cocService.getByPart(partId)));
    }
}
