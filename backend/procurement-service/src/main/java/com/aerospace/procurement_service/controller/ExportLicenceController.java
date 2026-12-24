package com.aerospace.procurement_service.controller;

import com.aerospace.common.audit.Audited;
import com.aerospace.procurement_service.dto.ExportLicenceRequest;
import com.aerospace.procurement_service.dto.ExportLicenceResponse;
import com.aerospace.procurement_service.service.ExportLicenceService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/purchase-orders/export-licences")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('PROCUREMENT_OFFICER','QA_INSPECTOR','MANAGER','ADMIN')")
public class ExportLicenceController {

    private final ExportLicenceService exportLicenceService;

    @GetMapping
    public ResponseEntity<List<ExportLicenceResponse>> listAll() {
        return ResponseEntity.ok(exportLicenceService.listAll());
    }

    @Audited(action = "CREATE", entityType = "ExportLicence")
    @PreAuthorize("hasAnyRole('PROCUREMENT_OFFICER','MANAGER','ADMIN')")
    @PostMapping
    public ResponseEntity<ExportLicenceResponse> create(@Valid @RequestBody ExportLicenceRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(exportLicenceService.create(request));
    }

    @Audited(action = "UPDATE", entityType = "ExportLicence")
    @PreAuthorize("hasAnyRole('PROCUREMENT_OFFICER','MANAGER','ADMIN')")
    @PutMapping("/{id}")
    public ResponseEntity<ExportLicenceResponse> update(
            @PathVariable Long id, @Valid @RequestBody ExportLicenceRequest request) {
        return ResponseEntity.ok(exportLicenceService.update(id, request));
    }

    @Audited(action = "SCREEN_END_USER", entityType = "ExportLicence")
    @PreAuthorize("hasAnyRole('MANAGER','ADMIN')")
    @PostMapping("/{id}/screen")
    public ResponseEntity<ExportLicenceResponse> updateScreening(
            @PathVariable Long id, @RequestBody(required = false) Map<String, String> body) {
        return ResponseEntity.ok(exportLicenceService.updateScreening(
                id, body != null ? body.get("screeningStatus") : null,
                body != null ? body.get("screeningNotes") : null));
    }
}
