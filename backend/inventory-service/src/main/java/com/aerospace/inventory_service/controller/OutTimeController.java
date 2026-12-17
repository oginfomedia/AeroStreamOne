package com.aerospace.inventory_service.controller;

import com.aerospace.common.audit.Audited;
import com.aerospace.inventory_service.common.ApiResponse;
import com.aerospace.inventory_service.dto.BatchOutTimeDTO;
import com.aerospace.inventory_service.dto.OutTimeActionRequestDTO;
import com.aerospace.inventory_service.dto.OutTimeRetestRequestDTO;
import com.aerospace.inventory_service.service.OutTimeService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/inventory")
@RequiredArgsConstructor
public class OutTimeController {

    private final OutTimeService outTimeService;

    @PreAuthorize("!hasRole('SUPPLIER')")
    @GetMapping("/{partId}/out-time")
    public ResponseEntity<ApiResponse<List<BatchOutTimeDTO>>> list(@PathVariable Long partId) {
        return ResponseEntity.ok(new ApiResponse<>("SUCCESS", outTimeService.listPartOutTimes(partId)));
    }

    @Audited(action = "OUT_TIME_CHECK_OUT", entityType = "BatchOutTime")
    @PreAuthorize("hasAnyRole('STORE_KEEPER','PRODUCTION_ENGINEER','MANAGER','ADMIN')")
    @PostMapping("/{partId}/batches/{batchNumber}/check-out")
    public ResponseEntity<ApiResponse<BatchOutTimeDTO>> checkOut(
            @PathVariable Long partId, @PathVariable String batchNumber,
            @RequestBody(required = false) OutTimeActionRequestDTO req) {
        return ResponseEntity.ok(new ApiResponse<>("CHECKED_OUT",
                outTimeService.checkOut(partId, batchNumber, req)));
    }

    @Audited(action = "OUT_TIME_CHECK_IN", entityType = "BatchOutTime")
    @PreAuthorize("hasAnyRole('STORE_KEEPER','PRODUCTION_ENGINEER','MANAGER','ADMIN')")
    @PostMapping("/{partId}/batches/{batchNumber}/check-in")
    public ResponseEntity<ApiResponse<BatchOutTimeDTO>> checkIn(
            @PathVariable Long partId, @PathVariable String batchNumber,
            @RequestBody(required = false) OutTimeActionRequestDTO req) {
        return ResponseEntity.ok(new ApiResponse<>("CHECKED_IN",
                outTimeService.checkIn(partId, batchNumber, req)));
    }

    @Audited(action = "OUT_TIME_RETEST", entityType = "BatchOutTime")
    @PreAuthorize("hasAnyRole('QA_INSPECTOR','MANAGER','ADMIN')")
    @PostMapping("/{partId}/batches/{batchNumber}/retest-extension")
    public ResponseEntity<ApiResponse<BatchOutTimeDTO>> retestExtension(
            @PathVariable Long partId, @PathVariable String batchNumber,
            @RequestBody OutTimeRetestRequestDTO req) {
        return ResponseEntity.ok(new ApiResponse<>("EXTENDED",
                outTimeService.recordRetestExtension(partId, batchNumber, req)));
    }
}