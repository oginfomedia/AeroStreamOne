package com.aerospace.inventory_service.controller;

import com.aerospace.common.audit.Audited;
import com.aerospace.inventory_service.common.ApiResponse;
import com.aerospace.inventory_service.dto.PartAlternateRequestDTO;
import com.aerospace.inventory_service.dto.PartAlternateResponseDTO;
import com.aerospace.inventory_service.service.PartAlternateService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/inventory")
@RequiredArgsConstructor
public class PartAlternateController {

    private final PartAlternateService alternateService;

    @PreAuthorize("!hasRole('SUPPLIER')")
    @GetMapping("/parts/{partId}/alternates")
    public ResponseEntity<ApiResponse<List<PartAlternateResponseDTO>>> getAlternates(@PathVariable Long partId) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", alternateService.getAlternates(partId)));
    }

    @Audited(action = "ADD_ALTERNATE", entityType = "Part")
    @PreAuthorize("hasAnyRole('PRODUCTION_ENGINEER','STORE_KEEPER','MANAGER','ADMIN')")
    @PostMapping("/parts/{partId}/alternates")
    public ResponseEntity<ApiResponse<PartAlternateResponseDTO>> addAlternate(
            @PathVariable Long partId, @Valid @RequestBody PartAlternateRequestDTO request) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", alternateService.addAlternate(partId, request)));
    }

    @Audited(action = "REMOVE_ALTERNATE", entityType = "Part")
    @PreAuthorize("hasAnyRole('PRODUCTION_ENGINEER','STORE_KEEPER','MANAGER','ADMIN')")
    @DeleteMapping("/parts/{partId}/alternates/{alternatePartId}")
    public ResponseEntity<ApiResponse<String>> removeAlternate(
            @PathVariable Long partId, @PathVariable Long alternatePartId) {
        alternateService.removeAlternate(partId, alternatePartId);
        return ResponseEntity.ok(new ApiResponse<>("REMOVED", "Alternate part removed"));
    }
}