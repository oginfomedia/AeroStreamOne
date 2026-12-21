package com.aerospace.production_resource_service.controller;

import com.aerospace.common.audit.Audited;
import com.aerospace.production_resource_service.common.ApiResponse;
import com.aerospace.production_resource_service.dto.ToolingReservationRequestDTO;
import com.aerospace.production_resource_service.dto.ToolingReservationResponseDTO;
import com.aerospace.production_resource_service.service.ToolingReservationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/v1/resources/tooling-reservations")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('PRODUCTION_SUPERVISOR','PRODUCTION_ENGINEER','MAINTENANCE_ENGINEER','MANAGER','ADMIN')")
public class ToolingReservationController {

    private final ToolingReservationService reservationService;

    @Audited(action = "CREATE", entityType = "ToolingReservation")
    @PreAuthorize("hasAnyRole('PRODUCTION_SUPERVISOR','PRODUCTION_ENGINEER','MANAGER','ADMIN')")
    @PostMapping
    public ResponseEntity<ApiResponse<ToolingReservationResponseDTO>> createReservation(
            @Valid @RequestBody ToolingReservationRequestDTO dto,
            org.springframework.security.core.Authentication authentication) {
        if (authentication != null && authentication.getName() != null && !authentication.getName().isBlank()) {
            dto.setCreatedBy(authentication.getName());
        }
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new ApiResponse<>("RESERVATION_CREATED", reservationService.createReservation(dto)));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<ToolingReservationResponseDTO>>> listReservations(
            @RequestParam(required = false) Long toolingId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to,
            @RequestParam(required = false) Long productionOrderId,
            @RequestParam(required = false) String status) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS",
                reservationService.listReservations(toolingId, from, to, productionOrderId, status)));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<ToolingReservationResponseDTO>> getReservation(@PathVariable Long id) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", reservationService.getById(id)));
    }

    @GetMapping("/active-conflict")
    public ResponseEntity<ApiResponse<ToolingReservationResponseDTO>> checkActiveConflict(
            @RequestParam Long toolingId, @RequestParam Long excludeProductionOrderId) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS",
                reservationService.checkActiveConflict(toolingId, excludeProductionOrderId)));
    }

    @Audited(action = "UPDATE", entityType = "ToolingReservation")
    @PreAuthorize("hasAnyRole('PRODUCTION_SUPERVISOR','PRODUCTION_ENGINEER','MANAGER','ADMIN')")
    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<ToolingReservationResponseDTO>> updateReservation(
            @PathVariable Long id, @Valid @RequestBody ToolingReservationRequestDTO dto) {
        return ResponseEntity.ok(new ApiResponse<>("RESERVATION_UPDATED", reservationService.updateReservation(id, dto)));
    }

    @Audited(action = "CANCEL", entityType = "ToolingReservation")
    @PreAuthorize("hasAnyRole('PRODUCTION_SUPERVISOR','PRODUCTION_ENGINEER','MANAGER','ADMIN')")
    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> cancelReservation(@PathVariable Long id) {
        reservationService.cancelReservation(id);
        return ResponseEntity.ok(new ApiResponse<>("RESERVATION_CANCELLED", null));
    }
}
