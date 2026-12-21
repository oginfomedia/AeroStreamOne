package com.aerospace.qa_service.controller;

import com.aerospace.common.audit.Audited;
import com.aerospace.qa_service.common.ApiResponse;
import com.aerospace.qa_service.dto.CalibrationRecordResponseDTO;
import com.aerospace.qa_service.dto.CalibrationRequestDTO;
import com.aerospace.qa_service.dto.CalibrationUsabilityDTO;
import com.aerospace.qa_service.dto.EquipmentRequestDTO;
import com.aerospace.qa_service.dto.EquipmentResponseDTO;
import com.aerospace.qa_service.dto.GageRrRequestDTO;
import com.aerospace.qa_service.dto.GageRrResponseDTO;
import com.aerospace.qa_service.dto.OutOfToleranceImpactDTO;
import com.aerospace.qa_service.service.CalibrationService;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/qa/calibration")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('QA_INSPECTOR','MANAGER','ADMIN')")
public class CalibrationController {

    private final CalibrationService calibrationService;

    // POST /api/v1/qa/calibration/equipment — register a new gauge/tool/instrument
    @Audited(action = "CREATE", entityType = "Equipment")
    @PostMapping("/equipment")
    public ResponseEntity<ApiResponse<EquipmentResponseDTO>> registerEquipment(
            @Valid @RequestBody EquipmentRequestDTO dto) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new ApiResponse<>("EQUIPMENT_REGISTERED", calibrationService.registerEquipment(dto)));
    }

    // GET /api/v1/qa/calibration/equipment?status=ACTIVE
    // PRODUCTION_ENGINEER may read the list too — the shop-floor stage form offers it
    // as suggestions for the calibrated tool tag (read-only, no calibration data changes).
    @PreAuthorize("hasAnyRole('QA_INSPECTOR','PRODUCTION_ENGINEER','MANAGER','ADMIN')")
    @GetMapping("/equipment")
    public ResponseEntity<ApiResponse<List<EquipmentResponseDTO>>> listEquipment(
            @RequestParam(required = false) String status) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", calibrationService.listEquipment(status)));
    }

    // GET /api/v1/qa/calibration/equipment/usability?assetTag=TW-001 — verdict on whether
    // a gauge may be used right now (unknown / OUT_OF_SERVICE / RETIRED / never
    // calibrated / overdue → usable=false with the reason). Called by production-service
    // (forwarding the caller's JWT) before an eDHR stage records the tag.
    @PreAuthorize("hasAnyRole('QA_INSPECTOR','PRODUCTION_ENGINEER','MANAGER','ADMIN')")
    @GetMapping("/equipment/usability")
    public ResponseEntity<ApiResponse<CalibrationUsabilityDTO>> checkUsability(@RequestParam String assetTag) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", calibrationService.checkUsability(assetTag)));
    }

    // GET /api/v1/qa/calibration/equipment/due?withinDays=30 — due-soon + overdue list
    @GetMapping("/equipment/due")
    public ResponseEntity<ApiResponse<List<EquipmentResponseDTO>>> getDueList(
            @RequestParam(defaultValue = "30") int withinDays) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", calibrationService.getDueList(withinDays)));
    }

    // GET /api/v1/qa/calibration/equipment/5 — also called by production-resource-service
    // (forwarding the caller's own JWT) to check a Machine's linked equipment before
    // letting it be assigned to a stage, so PRODUCTION_ENGINEER needs read access too.
    @PreAuthorize("hasAnyRole('QA_INSPECTOR','PRODUCTION_ENGINEER','MANAGER','ADMIN')")
    @GetMapping("/equipment/{id}")
    public ResponseEntity<ApiResponse<EquipmentResponseDTO>> getEquipment(@PathVariable Long id) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", calibrationService.getEquipmentById(id)));
    }
 
    // POST /api/v1/qa/calibration/equipment/5/calibrate — record a calibration event
    @Audited(action = "CALIBRATE", entityType = "Equipment")
    @PostMapping("/equipment/{id}/calibrate")
    public ResponseEntity<ApiResponse<CalibrationRecordResponseDTO>> recordCalibration(
            @PathVariable Long id, @Valid @RequestBody CalibrationRequestDTO dto,
            Authentication authentication) {
        dto.setPerformedBy(null);
        dto.setPerformedByUsername(null);
        if (authentication != null && authentication.getName() != null) {
            String fullName = authentication.getDetails() instanceof String s && !s.isBlank() ? s : null;
            dto.setPerformedByUsername(authentication.getName());
            dto.setPerformedBy(fullName != null ? fullName : authentication.getName());
        }
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new ApiResponse<>("CALIBRATION_RECORDED", calibrationService.recordCalibration(id, dto)));
    }

    // GET /api/v1/qa/calibration/equipment/5/history
    @GetMapping("/equipment/{id}/history")
    public ResponseEntity<ApiResponse<List<CalibrationRecordResponseDTO>>> getHistory(@PathVariable Long id) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", calibrationService.getHistory(id)));
    }

    // Out-of-Tolerance Impact Reports (by equipment ID or by physical asset tag)
    @GetMapping("/equipment/{id}/impact-report")
    public ResponseEntity<ApiResponse<OutOfToleranceImpactDTO>> getImpactByEquipment(@PathVariable Long id) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", calibrationService.getOutOfToleranceImpact(id)));
    }

    @GetMapping("/impact-report")
    public ResponseEntity<ApiResponse<OutOfToleranceImpactDTO>> getImpactByAssetTag(@RequestParam String assetTag) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", calibrationService.getOutOfToleranceImpactByAssetTag(assetTag)));
    }

    // Step 3C: AIAG MSA Gage R&R Studies per gauge
    @Audited(action = "GAGE_RR", entityType = "Equipment")
    @PostMapping("/equipment/{id}/gage-rr")
    public ResponseEntity<ApiResponse<GageRrResponseDTO>> recordGageRrStudy(
            @PathVariable Long id,
            @Valid @RequestBody GageRrRequestDTO dto,
            Authentication authentication) {
        String actor = authentication != null ? authentication.getName() : "system";
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new ApiResponse<>("GAGE_RR_RECORDED", calibrationService.recordGageRrStudy(id, dto, actor)));
    }

    @PreAuthorize("hasAnyRole('QA_INSPECTOR','PRODUCTION_ENGINEER','MANAGER','ADMIN')")
    @GetMapping("/equipment/{id}/gage-rr")
    public ResponseEntity<ApiResponse<List<GageRrResponseDTO>>> getGageRrStudies(@PathVariable Long id) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", calibrationService.getGageRrStudies(id)));
    }
}
