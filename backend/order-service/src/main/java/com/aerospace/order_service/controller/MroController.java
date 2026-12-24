package com.aerospace.order_service.controller;

import com.aerospace.common.audit.Audited;
import com.aerospace.order_service.dto.ApiResponse;
import com.aerospace.order_service.dto.MroDTOs.*;
import com.aerospace.order_service.service.MroAirworthinessService;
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
public class MroController {

    private final MroAirworthinessService mroService;

    // ── Aircraft Fleet Registry & Check Due List ─────────────────────────────

    @GetMapping("/aircraft")
    public ResponseEntity<ApiResponse<List<AircraftResponse>>> listAircraft() {
        return ResponseEntity.ok(ApiResponse.success(mroService.listAircraft()));
    }

    @GetMapping("/aircraft/{id}")
    public ResponseEntity<ApiResponse<AircraftResponse>> getAircraft(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success(mroService.getAircraft(id)));
    }

    @Audited(action = "REGISTER_AIRCRAFT", entityType = "MroAircraft")
    @PostMapping("/aircraft")
    public ResponseEntity<ApiResponse<AircraftResponse>> registerAircraft(@Valid @RequestBody RegisterAircraftRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Aircraft registered", mroService.registerAircraft(req)));
    }

    @PostMapping("/aircraft/{id}/flight-log")
    public ResponseEntity<ApiResponse<AircraftResponse>> logFlight(
            @PathVariable Long id, @Valid @RequestBody FlightLogRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Flight hours & component times updated",
                mroService.logFlightUtilization(id, req)));
    }

    @PostMapping("/aircraft/{id}/checks/{checkType}/complete")
    public ResponseEntity<ApiResponse<AircraftResponse>> completeCheck(
            @PathVariable Long id, @PathVariable String checkType) {
        return ResponseEntity.ok(ApiResponse.success("Check interval reset",
                mroService.recordCheckCompleted(id, checkType)));
    }

    // ── Installed Component Tree ─────────────────────────────────────────────

    @GetMapping("/aircraft/{id}/components")
    public ResponseEntity<ApiResponse<List<ComponentNodeDTO>>> componentTree(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success(mroService.getComponentTree(id)));
    }

    @PostMapping("/aircraft/{id}/components")
    public ResponseEntity<ApiResponse<ComponentNodeDTO>> installComponent(
            @PathVariable Long id, @Valid @RequestBody InstallComponentRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Component installed", mroService.installComponent(id, req)));
    }

    @PostMapping("/components/{componentId}/remove")
    public ResponseEntity<ApiResponse<Void>> removeComponent(@PathVariable Long componentId) {
        mroService.removeComponent(componentId);
        return ResponseEntity.ok(ApiResponse.success("Component removed", null));
    }

    // ── AD / SB Directives ───────────────────────────────────────────────────

    @GetMapping("/aircraft/{id}/ad-sb")
    public ResponseEntity<ApiResponse<List<AdSbResponse>>> listAdSb(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success(mroService.listAdSb(id)));
    }

    @PostMapping("/aircraft/{id}/ad-sb")
    public ResponseEntity<ApiResponse<AdSbResponse>> addAdSb(
            @PathVariable Long id, @Valid @RequestBody AddAdSbRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("AD/SB directive tracked", mroService.addAdSb(id, req)));
    }

    @PostMapping("/ad-sb/{directiveId}/comply")
    public ResponseEntity<ApiResponse<AdSbResponse>> complyAdSb(
            @PathVariable Long directiveId, @Valid @RequestBody ComplyAdSbRequest req, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Compliance recorded",
                mroService.complyAdSb(directiveId, req, auth.getName())));
    }

    // ── MEL / CDL Deferrals ──────────────────────────────────────────────────

    @GetMapping("/aircraft/{id}/mel")
    public ResponseEntity<ApiResponse<List<MelResponse>>> listMel(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success(mroService.listMel(id)));
    }

    @PostMapping("/aircraft/{id}/mel")
    public ResponseEntity<ApiResponse<MelResponse>> addMel(
            @PathVariable Long id, @Valid @RequestBody AddMelRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("MEL deferral logged", mroService.addMel(id, req)));
    }

    @PostMapping("/mel/{melId}/clear")
    public ResponseEntity<ApiResponse<MelResponse>> clearMel(@PathVariable Long melId, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("MEL cleared", mroService.clearMel(melId, auth.getName())));
    }

    // ── Task Cards & Licensed Mechanic Sign-Off ──────────────────────────────

    @GetMapping("/task-cards")
    public ResponseEntity<ApiResponse<List<TaskCardResponse>>> listTaskCards(
            @RequestParam(required = false) Long aircraftId,
            @RequestParam(required = false) Long workOrderId) {
        return ResponseEntity.ok(ApiResponse.success(mroService.listTaskCards(aircraftId, workOrderId)));
    }

    @PostMapping("/task-cards")
    public ResponseEntity<ApiResponse<TaskCardResponse>> createTaskCard(
            @Valid @RequestBody CreateTaskCardRequest req, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Task card created", mroService.createTaskCard(req, auth.getName())));
    }

    @PostMapping("/task-cards/{cardId}/customer-approval")
    public ResponseEntity<ApiResponse<TaskCardResponse>> customerApprove(
            @PathVariable Long cardId, @Valid @RequestBody CustomerApprovalRequest req, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Customer approval updated",
                mroService.customerApproveTaskCard(cardId, req, auth.getName())));
    }

    @Audited(action = "SIGN_OFF_TASK_CARD", entityType = "MroTaskCard")
    @PostMapping("/task-cards/{cardId}/sign-off")
    public ResponseEntity<ApiResponse<TaskCardResponse>> signOff(
            @PathVariable Long cardId, @Valid @RequestBody SignOffTaskCardRequest req, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Task card signed off with Part 145 licence verification",
                mroService.signOffTaskCard(cardId, req, auth.getName())));
    }
}
