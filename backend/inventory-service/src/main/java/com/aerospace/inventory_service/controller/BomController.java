package com.aerospace.inventory_service.controller;

import com.aerospace.common.audit.Audited;
import com.aerospace.inventory_service.common.ApiResponse;
import com.aerospace.inventory_service.dto.BomExplodedNodeDTO;
import com.aerospace.inventory_service.dto.BomHeaderRequestDTO;
import com.aerospace.inventory_service.dto.BomHeaderResponseDTO;
import com.aerospace.inventory_service.service.BomService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;

@RestController
@RequestMapping("/api/v1/inventory/bom")
@RequiredArgsConstructor
public class BomController {

    private final BomService bomService;

    @Audited(action = "SAVE_BOM", entityType = "BomHeader")
    @PreAuthorize("hasAnyRole('PRODUCTION_ENGINEER','MANAGER','ADMIN')")
    @PostMapping
    public ResponseEntity<ApiResponse<BomHeaderResponseDTO>> saveBom(@Valid @RequestBody BomHeaderRequestDTO request) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", bomService.saveOrUpdateBom(request)));
    }

    @PreAuthorize("!hasRole('SUPPLIER')")
    @GetMapping("/part/{parentPartId}")
    public ResponseEntity<ApiResponse<List<BomHeaderResponseDTO>>> getBomsForPart(@PathVariable Long parentPartId) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", bomService.getBomsForPart(parentPartId)));
    }

    @PreAuthorize("!hasRole('SUPPLIER')")
    @GetMapping("/part/{parentPartId}/explode")
    public ResponseEntity<ApiResponse<List<BomExplodedNodeDTO>>> explodeBom(
            @PathVariable Long parentPartId,
            @RequestParam(defaultValue = "EBOM") String bomType,
            @RequestParam(defaultValue = "1") BigDecimal qty,
            @RequestParam(defaultValue = "false") boolean flattenPhantoms) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS",
                bomService.explodeBom(parentPartId, bomType, qty, flattenPhantoms)));
    }

    @Audited(action = "CLONE_EBOM_TO_MBOM", entityType = "BomHeader")
    @PreAuthorize("hasAnyRole('PRODUCTION_ENGINEER','MANAGER','ADMIN')")
    @PostMapping("/{ebomId}/clone-to-mbom")
    public ResponseEntity<ApiResponse<BomHeaderResponseDTO>> cloneToMbom(
            @PathVariable Long ebomId,
            @RequestParam(required = false) String targetRevision) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", bomService.cloneEbomToMbom(ebomId, targetRevision)));
    }

    @Audited(action = "DELETE_BOM", entityType = "BomHeader")
    @PreAuthorize("hasAnyRole('PRODUCTION_ENGINEER','MANAGER','ADMIN')")
    @DeleteMapping("/{bomId}")
    public ResponseEntity<ApiResponse<String>> deleteBom(@PathVariable Long bomId) {
        bomService.deleteBom(bomId);
        return ResponseEntity.ok(new ApiResponse<>("DELETED", "BOM deleted"));
    }
}