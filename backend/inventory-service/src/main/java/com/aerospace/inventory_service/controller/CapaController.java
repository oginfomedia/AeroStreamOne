package com.aerospace.inventory_service.controller;

import com.aerospace.inventory_service.common.ApiResponse;
import com.aerospace.inventory_service.dto.CapaEffectivenessRequest;
import com.aerospace.inventory_service.dto.CapaOpenRequest;
import com.aerospace.inventory_service.dto.CapaResponse;
import com.aerospace.inventory_service.dto.CapaTransitionRequest;
import com.aerospace.inventory_service.security.CurrentUser;
import com.aerospace.inventory_service.service.CapaService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/inventory")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('QA_INSPECTOR','MANAGER','ADMIN')")
public class CapaController {

    private final CapaService capaService;

    // Every CAPA step is signed by the logged-in user — the name typed in the browser is ignored.
    private static CapaTransitionRequest signed(CapaTransitionRequest request, Authentication authentication) {
        request.setActor(CurrentUser.displayName(authentication));
        request.setActorUsername(CurrentUser.username(authentication));
        return request;
    }

    @PostMapping("/ncr/{ncrId}/capa")
    public ResponseEntity<ApiResponse<CapaResponse>> open(
            @PathVariable Long ncrId, @Valid @RequestBody CapaOpenRequest request, Authentication authentication) {
        request.setCreatedBy(CurrentUser.displayName(authentication));
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new ApiResponse<>("CAPA_OPENED", capaService.openCapa(ncrId, request)));
    }

    @PostMapping("/capa/standalone")
    public ResponseEntity<ApiResponse<CapaResponse>> openStandalone(
            @Valid @RequestBody CapaOpenRequest request, Authentication authentication) {
        request.setCreatedBy(CurrentUser.displayName(authentication));
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new ApiResponse<>("CAPA_OPENED", capaService.openStandaloneCapa(request)));
    }

    @GetMapping("/ncr/{ncrId}/capa")
    public ResponseEntity<ApiResponse<List<CapaResponse>>> byNcr(@PathVariable Long ncrId) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", capaService.getByNcr(ncrId)));
    }

    @GetMapping("/capa")
    public ResponseEntity<ApiResponse<List<CapaResponse>>> getAll(@RequestParam(required = false) String status) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", capaService.getAll(status)));
    }

    @GetMapping("/capa/{id}")
    public ResponseEntity<ApiResponse<CapaResponse>> getById(@PathVariable Long id) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", capaService.getById(id)));
    }

    @GetMapping("/capa/{id}/verify-signature")
    public ResponseEntity<ApiResponse<CapaResponse>> verifySignature(@PathVariable Long id) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", capaService.verifySignature(id)));
    }

    @PostMapping("/capa/{id}/root-cause")
    public ResponseEntity<ApiResponse<CapaResponse>> rootCause(@PathVariable Long id, @Valid @RequestBody CapaTransitionRequest request, Authentication authentication) {
        return ResponseEntity.ok(new ApiResponse<>("CAPA_ROOT_CAUSE_LOGGED", capaService.logRootCause(id, signed(request, authentication))));
    }

    @PostMapping("/capa/{id}/action-plan")
    public ResponseEntity<ApiResponse<CapaResponse>> actionPlan(@PathVariable Long id, @Valid @RequestBody CapaTransitionRequest request, Authentication authentication) {
        return ResponseEntity.ok(new ApiResponse<>("CAPA_ACTION_PLANNED", capaService.planActions(id, signed(request, authentication))));
    }

    @PostMapping("/capa/{id}/start")
    public ResponseEntity<ApiResponse<CapaResponse>> start(@PathVariable Long id, @Valid @RequestBody CapaTransitionRequest request, Authentication authentication) {
        return ResponseEntity.ok(new ApiResponse<>("CAPA_IN_PROGRESS", capaService.startImplementation(id, signed(request, authentication))));
    }

    @PostMapping("/capa/{id}/submit-verification")
    public ResponseEntity<ApiResponse<CapaResponse>> submitVerification(@PathVariable Long id, @Valid @RequestBody CapaTransitionRequest request, Authentication authentication) {
        return ResponseEntity.ok(new ApiResponse<>("CAPA_PENDING_VERIFICATION", capaService.submitForVerification(id, signed(request, authentication))));
    }

    @PostMapping("/capa/{id}/close")
    public ResponseEntity<ApiResponse<CapaResponse>> close(@PathVariable Long id, @Valid @RequestBody CapaTransitionRequest request, Authentication authentication) {
        return ResponseEntity.ok(new ApiResponse<>("CAPA_CLOSED", capaService.verifyAndClose(id, signed(request, authentication))));
    }

    @PostMapping("/capa/{id}/reject")
    public ResponseEntity<ApiResponse<CapaResponse>> reject(@PathVariable Long id, @Valid @RequestBody CapaTransitionRequest request, Authentication authentication) {
        return ResponseEntity.ok(new ApiResponse<>("CAPA_REJECTED", capaService.reject(id, signed(request, authentication))));
    }

    @PostMapping("/capa/{id}/effectiveness-check")
    public ResponseEntity<ApiResponse<CapaResponse>> recordEffectivenessCheck(
            @PathVariable Long id,
            @Valid @RequestBody CapaEffectivenessRequest request,
            Authentication authentication) {
        return ResponseEntity.ok(new ApiResponse<>("CAPA_EFFECTIVENESS_RECORDED",
                capaService.recordEffectivenessCheck(id, request, CurrentUser.displayName(authentication))));
    }
}